package com.abhi.politico

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.abhi.politico.data.ContentState
import com.abhi.politico.ui.ArticlePage
import com.abhi.politico.ui.BillPage
import com.abhi.politico.ui.Block
import com.abhi.politico.ui.CodeScreen
import com.abhi.politico.ui.DictionaryScreen
import com.abhi.politico.ui.Edge
import com.abhi.politico.ui.LearnScreen
import com.abhi.politico.ui.LessonPage
import com.abhi.politico.ui.LocalPalette
import com.abhi.politico.ui.MissingPage
import com.abhi.politico.ui.Panel
import com.abhi.politico.ui.PanelSheet
import com.abhi.politico.ui.PoliticoTheme
import com.abhi.politico.ui.SavedScreen
import com.abhi.politico.ui.SearchScreen
import com.abhi.politico.ui.SettingsScreen
import com.abhi.politico.ui.TodayScreen
import com.abhi.politico.ui.TrackerScreen
import com.abhi.politico.ui.Type

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val app = application as PoliticoApp
        splash.setKeepOnScreenCondition { !app.content.state.value.ready }
        com.abhi.politico.data.Origin.codeFrom(intent)?.let(app::enterCode)
        enableEdgeToEdge()
        setContent {
            val shade by app.settings.shade.collectAsStateWithLifecycle()
            val size by app.settings.size.collectAsStateWithLifecycle()
            PoliticoTheme(shade, size) {
                val night = LocalPalette.current.night
                LaunchedEffect(night) {
                    val bars = if (night) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    enableEdgeToEdge(bars, bars)
                }
                Root(app)
            }
        }
    }
}

private val TABS = listOf("today" to "Today", "tracker" to "Tracker", "learn" to "Learn", "dictionary" to "Dictionary")

@Composable
private fun Root(app: PoliticoApp) {
    val state by app.content.state.collectAsStateWithLifecycle()
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize().background(p.ground).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
        if (state.ready) { if (state.hasKey) Pages(app, state) else Box(Modifier.navigationBarsPadding()) { CodeScreen(state, app::enterCode) } }
    }
}

@Composable
private fun Pages(app: PoliticoApp, state: ContentState) {
    val saved by app.saved.state.collectAsStateWithLifecycle()
    val nav = rememberNavController(); val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    var panel by remember { mutableStateOf<Panel?>(null) }
    val show: (Panel) -> Unit = remember { { panel = it } }
    val go: (String) -> Unit = remember(nav) { { r ->
        // A second tap on the same row does nothing. One article opening another still adds a page, so Back returns to the first.
        val now = nav.currentBackStackEntry; val at = now?.destination?.route?.replace("{id}", now.arguments?.getString("id").orEmpty())
        if (at != r) nav.navigate(r)
    } }
    val back: () -> Unit = remember(nav) { { if (!nav.popBackStack()) nav.navigate("today") } }
    val ed = state.edition
    val tabs = route == null || TABS.any { it.first == route }
    Column(if (tabs) Modifier else Modifier.navigationBarsPadding()) {
        NavHost(
            nav, "today", Modifier.weight(1f),
            enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None }, popExitTransition = { ExitTransition.None },
        ) {
            composable("today") { TodayScreen(state, go) }
            composable("tracker") { TrackerScreen(state, go) }
            composable("learn") { LearnScreen(state, go) }
            composable("dictionary") { DictionaryScreen(state, go) { show(Panel.Word(it)) } }
            composable("saved") { SavedScreen(saved, back, go) }
            composable("search") { SearchScreen(ed, back, go) { show(Panel.Word(it)) } }
            composable("settings") {
                val shade by app.settings.shade.collectAsStateWithLifecycle(); val size by app.settings.size.collectAsStateWithLifecycle()
                val newer by app.updater.newer.collectAsStateWithLifecycle()
                SettingsScreen(state, shade, size, newer, back, app.settings::set, app.settings::set, { app.refresh(true) }, app::forgetCode)
            }
            composable("article/{id}") { e ->
                val id = e.arguments?.getString("id").orEmpty(); val kept = saved.firstOrNull { it.article.id == id }?.article
                val a = ed?.article(id) ?: kept
                if (a == null) MissingPage(back) else ArticlePage(a, ed, kept != null, back, { app.saved.toggle(a) }, go, show)
            }
            composable("bill/{id}") { e -> val b = ed?.bill(e.arguments?.getString("id")); if (b == null || ed == null) MissingPage(back) else BillPage(b, ed, back, go) }
            composable("lesson/{id}") { e -> val l = ed?.lesson(e.arguments?.getString("id")); if (l == null || ed == null) MissingPage(back) else LessonPage(l, ed, back, show) }
        }
        if (tabs) TabBar(route) { r ->
            nav.navigate(r) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true }
        }
    }
    panel?.let { PanelSheet(it, ed, { panel = null }, go) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TabBar(route: String?, open: (String) -> Unit) {
    val p = LocalPalette.current
    FlowRow(Modifier.fillMaxWidth().background(p.bar).navigationBarsPadding().padding(horizontal = Edge - 8.dp, vertical = 4.dp).selectableGroup(), Arrangement.SpaceBetween) {
        for ((r, label) in TABS) {
            val on = r == route
            Box(Modifier.heightIn(min = 48.dp).clip(Block).selectable(on, role = Role.Tab) { open(r) }.padding(horizontal = 8.dp).testTag("tab_$r"), Alignment.Center) {
                Text(label, style = Type.small, color = if (on) p.text else p.small, fontWeight = if (on) Type.heavy else FontWeight.Normal)
            }
        }
    }
}
