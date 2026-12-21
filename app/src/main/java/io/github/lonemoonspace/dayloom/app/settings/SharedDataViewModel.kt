package io.github.lonemoonspace.dayloom.app.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.error.toAppError
import io.github.lonemoonspace.dayloom.core.location.Place
import io.github.lonemoonspace.dayloom.core.location.PlaceBook
import io.github.lonemoonspace.dayloom.core.location.PlaceCandidate
import io.github.lonemoonspace.dayloom.core.location.PlaceSearch
import io.github.lonemoonspace.dayloom.core.secret.SecretState
import io.github.lonemoonspace.dayloom.core.secret.SecretStore
import io.github.lonemoonspace.dayloom.core.secret.SharedSecrets
import io.github.lonemoonspace.dayloom.core.storage.Saves
import java.util.Locale
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Which place the editor is for: a preset slot or an existing custom place ([id]), or a new custom place ([id] empty).
 * 编辑器针对哪个地点：预设位置或已有的自定义地点（[id]），或新的自定义地点（[id] 为空）。
 */
data class PlaceEditor(
    val id: String,
    val label: String = "",
    val results: List<PlaceCandidate> = emptyList(),
    val busy: Boolean = false,
    /** True after a search that found nothing. / 搜索后一个结果都没有时为 true。 */
    val noResults: Boolean = false,
    val error: AppError? = null,
    /** Why the last save failed; the editor stays open, so nothing typed is lost. / 上次保存为什么失败；编辑器保持打开，输入的内容不会丢。 */
    val saveError: AppError? = null,
    /**
     * A save is running: the actions that save stay disabled until it ends, or a second tap would store the place twice.
     * 正在保存：保存类的操作在结束前保持禁用，否则再点一下会把地点存成两份。
     */
    val saving: Boolean = false,
)

/**
 * The shared places and the Google key on the settings screen. Writes go through [saves], so leaving the screen right after a
 * change does not cancel it; the place editor closes only once its change is stored.
 * 设置页上共用的地点与 Google Key。写入经 [saves]，改完立刻离开页面也不会被取消；地点编辑器存好了才关。
 */
class SharedDataViewModel(
    private val places: PlaceBook,
    private val search: PlaceSearch,
    private val secrets: SecretStore,
    private val saves: Saves,
    /** Where blocking network calls run; production passes Dispatchers.IO. / 阻塞网络调用在哪里运行；生产环境传 Dispatchers.IO。 */
    private val ioContext: CoroutineContext,
) : ViewModel() {

    val placeList: StateFlow<List<Place>> = places.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The Google key place search uses; shared with modules that call Google. / 地点搜索用的 Google Key，与调用 Google 的模块共用。 */
    val googleKey: StateFlow<SecretState> = secrets.observe(SharedSecrets.GOOGLE_MAPS)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SecretState.EMPTY)

    private val _editor = MutableStateFlow<PlaceEditor?>(null)
    val editor: StateFlow<PlaceEditor?> = _editor.asStateFlow()

    private var work: Job? = null

    fun edit(place: Place?, presetId: String? = null) {
        work?.cancel()
        _editor.value = PlaceEditor(id = place?.id ?: presetId.orEmpty(), label = place?.label.orEmpty())
    }

    fun closeEditor() {
        work?.cancel()
        _editor.value = null
    }

    fun setLabel(label: String) = _editor.update { it?.copy(label = label) }

    fun search(query: String, locale: Locale) = runInEditor { editor ->
        val results = withContext(ioContext) { search.search(query, locale.language) }
        editor.copy(results = results, noResults = results.isEmpty())
    }

    fun saveGoogleKey(plain: String) {
        saves.launch { secrets.put(SharedSecrets.GOOGLE_MAPS, plain) }
    }

    fun choose(candidate: PlaceCandidate) {
        val editor = _editor.value ?: return
        val label = editor.label.trim()
        saveThenClose {
            if (editor.id.isEmpty()) places.addCustom(candidate, label) else places.put(candidate.toPlace(editor.id, label))
        }
    }

    /** Renames a custom place without searching again. / 不重新搜索，只给自定义地点改名。 */
    fun saveLabel(place: Place) {
        val label = _editor.value?.label?.trim() ?: return
        saveThenClose { places.put(place.copy(label = label)) }
    }

    fun remove(id: String) = saveThenClose { places.remove(id) }

    /**
     * Closes the editor once [write] is stored; if it fails, the editor stays open with the reason and can be tried again.
     * [write] 存好之后才关编辑器；失败时编辑器留着并写明原因，可以再试一次。
     */
    private fun saveThenClose(write: suspend () -> Unit) {
        val start = _editor.value ?: return
        if (start.saving) return
        work?.cancel()
        _editor.value = start.copy(busy = true, saving = true, saveError = null)
        work = viewModelScope.launch {
            val error = saves.await(write)
            _editor.update { current ->
                when {
                    current == null || current.id != start.id -> current
                    error == null -> null
                    else -> current.copy(busy = false, saving = false, saveError = error)
                }
            }
        }
    }

    private fun runInEditor(block: suspend (PlaceEditor) -> PlaceEditor) {
        val start = _editor.value ?: return
        // A search would stop waiting for the save, and the editor would never hear how it went. / 搜索会让编辑器不再等保存结果，也就不知道存没存好。
        if (start.saving) return
        work?.cancel()
        // The old reasons go, including why the last save failed. / 旧的原因都清掉，包括上次保存失败的原因。
        val running = start.copy(busy = true, error = null, noResults = false, saveError = null)
        _editor.value = running
        work = viewModelScope.launch {
            val next = try {
                block(running)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                running.copy(error = e.toAppError())
            }
            // The user may have closed or switched the editor meanwhile; keep the label they typed. / 期间用户可能已关闭或切换编辑器；保留其输入的标签。
            _editor.update { current -> if (current?.id == start.id) next.copy(label = current.label, busy = false) else current }
        }
    }
}
