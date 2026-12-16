package io.github.lonemoonspace.dayloom.app

import io.github.lonemoonspace.dayloom.core.module.FeatureModule
import io.github.lonemoonspace.dayloom.feature.blanket.BlanketModule
import io.github.lonemoonspace.dayloom.feature.calendar.CalendarModule
import io.github.lonemoonspace.dayloom.feature.football.FootballModule
import io.github.lonemoonspace.dayloom.feature.news.NewsModule
import io.github.lonemoonspace.dayloom.feature.reminders.RemindersModule
import io.github.lonemoonspace.dayloom.feature.todo.TodoModule
import io.github.lonemoonspace.dayloom.feature.traffic.TrafficModule
import io.github.lonemoonspace.dayloom.feature.transit.BusModule
import io.github.lonemoonspace.dayloom.feature.transit.DeparturesModule
import io.github.lonemoonspace.dayloom.feature.transit.TrainModule
import io.github.lonemoonspace.dayloom.feature.weather.WeatherModule

/**
 * The only place that lists the app's modules; the order here is the default order of cards, tabs and settings sections.
 * Adding a module means adding one line here and nothing else outside the module's own package.
 * 唯一列出所有模块的地方；这里的顺序就是卡片、标签页与设置分区的默认顺序。
 * 加一个模块只需要在这里加一行，模块自己的包之外不用改任何东西。
 */
object ModuleRegistry {
    val modules: List<FeatureModule> = listOf<FeatureModule>(
        CalendarModule,
        WeatherModule,
        TrainModule,
        BusModule,
        DeparturesModule,
        TrafficModule,
        TodoModule,
        RemindersModule,
        FootballModule,
        NewsModule,
        BlanketModule,
    ) + variantModules
}
