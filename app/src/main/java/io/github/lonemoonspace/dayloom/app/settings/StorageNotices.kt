package io.github.lonemoonspace.dayloom.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.i18n.asString
import io.github.lonemoonspace.dayloom.core.i18n.uiText
import io.github.lonemoonspace.dayloom.core.storage.StorageProblem
import io.github.lonemoonspace.dayloom.core.storage.StoredItem
import io.github.lonemoonspace.dayloom.core.ui.DialogColumn
import io.github.lonemoonspace.dayloom.core.ui.FlushTextButton
import io.github.lonemoonspace.dayloom.core.ui.InfoCard
import io.github.lonemoonspace.dayloom.core.ui.notSavedMessage

/**
 * What the notices say about stored data. A module is named by its title from the registry, so the notice names the module
 * the user knows.
 * 提示里怎么说存储的问题。模块用注册表里的名字称呼，提示里写的就是用户认识的模块名。
 */
class StorageTexts(private val moduleTitle: (String) -> Int?) {
    private fun module(id: String): Any = moduleTitle(id)?.let { uiText(it) } ?: UiText.Raw(id)

    fun title(problem: StorageProblem): UiText = when (val item = problem.item) {
        StoredItem.App -> uiText(R.string.storage_unreadable_app_title)
        StoredItem.Places -> uiText(R.string.storage_unreadable_places_title)
        is StoredItem.Module -> uiText(R.string.storage_unreadable_module_title, module(item.id))
        StoredItem.AllModules -> uiText(R.string.storage_started_over_modules_title)
        StoredItem.Keys -> uiText(R.string.storage_started_over_keys_title)
    }

    fun body(problem: StorageProblem): UiText {
        // A file started over without a copy says so instead of promising one. / 没留下副本就清空重来的文件如实说明，不许诺副本。
        val copied = (problem as? StorageProblem.StartedOver)?.copied ?: true
        return when (problem.item) {
            StoredItem.App -> uiText(R.string.storage_unreadable_app_body)
            StoredItem.Places -> uiText(R.string.storage_unreadable_places_body)
            is StoredItem.Module -> uiText(R.string.storage_unreadable_module_body)
            StoredItem.AllModules -> uiText(if (copied) R.string.storage_started_over_modules_body else R.string.storage_started_over_modules_body_not_copied)
            StoredItem.Keys -> uiText(if (copied) R.string.storage_started_over_keys_body else R.string.storage_started_over_keys_body_not_copied)
        }
    }

    /** The second line of the Home card. / 首页卡片的第二行。 */
    fun homeHint(item: StoredItem): UiText =
        uiText(if (item == StoredItem.Places) R.string.storage_home_hint_places else R.string.storage_home_hint_settings)

    fun confirmTitle(item: StoredItem): UiText = when (item) {
        StoredItem.App -> uiText(R.string.storage_start_over_app_title)
        StoredItem.Places -> uiText(R.string.storage_start_over_places_title)
        is StoredItem.Module -> uiText(R.string.storage_start_over_module_title, module(item.id))
        StoredItem.AllModules, StoredItem.Keys -> UiText.Raw("")
    }

    fun confirmBody(item: StoredItem): UiText = when (item) {
        StoredItem.App -> uiText(R.string.storage_start_over_app_body)
        StoredItem.Places -> uiText(R.string.storage_start_over_places_body)
        is StoredItem.Module -> uiText(R.string.storage_start_over_module_body)
        StoredItem.AllModules, StoredItem.Keys -> UiText.Raw("")
    }

    /**
     * The message for a failed save; a refused one names what could not be read and where to look.
     * 保存失败时的提示；被拒绝的保存说清是哪部分读不出来、去哪里看。
     */
    fun notSaved(error: AppError): UiText {
        if (error !is AppError.Unreadable) return error.notSavedMessage()
        val subject = when (val item = error.item) {
            StoredItem.App -> uiText(R.string.storage_subject_app)
            StoredItem.Places -> uiText(R.string.storage_subject_places)
            is StoredItem.Module -> uiText(R.string.storage_subject_module, module(item.id))
            StoredItem.AllModules, StoredItem.Keys -> return error.notSavedMessage()
        }
        return uiText(R.string.save_refused_unreadable, subject)
    }
}

/**
 * The notice at the top of Settings: what could not be read and what happens meanwhile, with Start over (asked once more)
 * for data kept as it was, or Got it for a file that was already started over.
 * 设置页最上面的说明：什么读不出来、这期间会怎样；原样保留的数据给「重新开始」（再确认一次），已经清空重来的文件给「知道了」。
 */
@Composable
fun StorageNoticeCard(problem: StorageProblem, texts: StorageTexts, onStartOver: (StoredItem) -> Unit, onAcknowledge: (StoredItem) -> Unit) {
    var confirming by rememberSaveable(problem) { mutableStateOf(false) }
    InfoCard(title = null) {
        Row(verticalAlignment = Alignment.Top) {
            NoticeIcon()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(texts.title(problem).asString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(texts.body(problem).asString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            when (problem) {
                is StorageProblem.Unreadable -> FlushTextButton(
                    onClick = { confirming = true },
                    atEnd = true,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.storage_start_over)) }
                is StorageProblem.StartedOver ->
                    FlushTextButton(onClick = { onAcknowledge(problem.item) }, atEnd = true) { Text(stringResource(R.string.storage_got_it)) }
            }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(texts.confirmTitle(problem.item).asString()) },
            text = { DialogColumn { Text(texts.confirmBody(problem.item).asString()) } },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onStartOver(problem.item)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.storage_start_over)) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

/**
 * The Home card for data that could not be read, shaped like the new-version card; it opens Settings and stays until the
 * problem is gone.
 * 首页上「读不出来」的卡片，样子和新版本卡片一样；点它打开设置页，问题消失之前一直在。
 */
@Composable
fun StorageHomeCard(problem: StorageProblem, texts: StorageTexts, onOpen: () -> Unit) {
    InfoCard(
        title = null,
        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.home_open_settings), role = Role.Button, onClick = onOpen),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NoticeIcon()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(texts.title(problem).asString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    texts.homeHint(problem.item).asString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NoticeIcon() {
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.errorContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_restore), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
    }
}
