package com.forensiccybertech.eagleye.ui.vulns

import com.forensiccybertech.eagleye.ui.components.AutoRefresh
import com.forensiccybertech.eagleye.ui.components.EmptyState
import com.forensiccybertech.eagleye.ui.components.ErrorState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.forensiccybertech.eagleye.EagleEyeApp
import com.forensiccybertech.eagleye.data.SoftwareItem
import com.forensiccybertech.eagleye.data.VulnApp
import com.forensiccybertech.eagleye.data.VulnExtraParser
import com.forensiccybertech.eagleye.data.VulnScan
import com.forensiccybertech.eagleye.ui.components.KpiCard
import com.forensiccybertech.eagleye.ui.components.MonoPill
import com.forensiccybertech.eagleye.ui.components.SeverityChip
import com.forensiccybertech.eagleye.ui.components.SuggestField
import com.forensiccybertech.eagleye.ui.components.TagChip
import com.forensiccybertech.eagleye.ui.components.eagleCardColors
import com.forensiccybertech.eagleye.ui.components.fmt
import com.forensiccybertech.eagleye.ui.components.interactive
import com.forensiccybertech.eagleye.ui.theme.Eagle
import com.forensiccybertech.eagleye.ui.theme.MonoSmall
import com.forensiccybertech.eagleye.util.ago
import com.forensiccybertech.eagleye.util.errorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val PAGE = 50   // same page size as the console

/** Offset-paged list state shared by Software and Apps. */
data class PagedUi<T>(
    val items: List<T> = emptyList(), val total: Int = 0, val loading: Boolean = true, val loadingMore: Boolean = false,
    val error: String? = null, val query: String = "",
)

/** Loads one page per call; [fetch] returns (items, total). Overlapping refreshes are cancelled. */
abstract class PagedViewModel<T> : ViewModel() {
    protected val state = MutableStateFlow(PagedUi<T>())
    val ui: StateFlow<PagedUi<T>> = state
    private var job: kotlinx.coroutines.Job? = null
    protected abstract suspend fun fetch(offset: Int, query: String): Pair<List<T>, Int>
    protected abstract fun key(t: T): Any

    fun search(q: String) { state.value = state.value.copy(query = q.trim()); load(true) }
    fun refresh() = load(true)
    fun loadMore() { val s = state.value; if (!s.loading && !s.loadingMore && s.items.size < s.total) load(false) }

    protected fun load(reset: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            val f = state.value
            state.value = f.copy(loading = reset, loadingMore = !reset, error = null)
            try {
                val (page, total) = fetch(if (reset) 0 else f.items.size, f.query)
                val cur = state.value
                state.value = cur.copy(items = (if (reset) page else cur.items + page).distinctBy(::key), total = total, loading = false, loadingMore = false)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                state.value = state.value.copy(error = errorMessage(e), loading = false, loadingMore = false)
            }
        }
    }
}

class SoftwareViewModel(private val app: EagleEyeApp, private val host: String?) : PagedViewModel<SoftwareItem>() {
    init { load(true) }
    override suspend fun fetch(offset: Int, query: String): Pair<List<SoftwareItem>, Int> {
        val p = VulnExtraParser.software(app.api.vulns.inventory(PAGE, offset, hostname = host, search = query.ifEmpty { null }).use { it.string() })
        return p.items to p.total
    }
    override fun key(t: SoftwareItem): Any = listOf(t.hostname, t.name, t.version, t.installDate, t.source)
}

class AppsViewModel(private val app: EagleEyeApp, private val host: String?) : PagedViewModel<VulnApp>() {
    init { load(true) }
    override suspend fun fetch(offset: Int, query: String): Pair<List<VulnApp>, Int> {
        val p = VulnExtraParser.apps(app.api.vulns.apps(PAGE, offset, host).use { it.string() })
        return p.apps to p.total
    }
    override fun key(t: VulnApp): Any = t.name to t.version
}

@Composable
private fun MoreButton(visible: Boolean, loading: Boolean, onClick: () -> Unit) {
    if (loading) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.dp) }
    else if (visible) TextButton(onClick, Modifier.fillMaxWidth()) { Text("Load more") }
}

// ───────────────────────── Software inventory ─────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoftwareScreen(app: EagleEyeApp, host: String?) {
    val vm: SoftwareViewModel = viewModel(key = "software-${host.orEmpty()}", factory = viewModelFactory { initializer { SoftwareViewModel(app, host) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    AutoRefresh(enabled = ui.items.size <= PAGE) { vm.refresh() }
    var query by rememberSaveable { mutableStateOf("") }
    val e = Eagle.colors
    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(16.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiCard("Installed applications", fmt(ui.total), MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth(),
                        footnote = "Discovered across all hosts")
                    SuggestField(query, { query = it }, "Search applications…", emptyList(), onPick = { query = it; vm.search(it) }, onSearch = { vm.search(query) }, modifier = Modifier.fillMaxWidth())
                }
            }
            ui.error?.let { item { ErrorState(it, vm::refresh) } }
            if (ui.items.isEmpty() && !ui.loading && ui.error == null) item { EmptyState("No software found.") }
            items(ui.items, key = { "${it.hostname}|${it.name}|${it.version}|${it.installDate}|${it.source}" }) { SoftwareCard(it) }
            item { MoreButton(ui.items.size < ui.total, ui.loadingMore, vm::loadMore) }
        }
    }
}

@Composable
private fun SoftwareCard(s: SoftwareItem) {
    val e = Eagle.colors
    Card(Modifier.fillMaxWidth().interactive(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.name.ifEmpty { "—" }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (s.version.isNotEmpty()) MonoPill(s.version)
            }
            if (s.publisher.isNotEmpty()) Text(s.publisher, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s.hostname.ifEmpty { "—" }, Modifier.weight(1f), style = MonoSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.installDate.isNotEmpty()) Text("Installed ${s.installDate.take(10)}", style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (s.source.isNotEmpty()) TagChip(s.source, e.info.fg, mono = true)
            }
        }
    }
}

// ───────────────────────── Vulnerable applications ─────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(app: EagleEyeApp, host: String?) {
    val vm: AppsViewModel = viewModel(key = "apps-${host.orEmpty()}", factory = viewModelFactory { initializer { AppsViewModel(app, host) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    AutoRefresh(enabled = ui.items.size <= PAGE) { vm.refresh() }
    val e = Eagle.colors
    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(16.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiCard("Vulnerable apps", fmt(ui.total), e.critical.fg, Modifier.weight(1f), footnote = "Ranked by risk exposure")
                    KpiCard("Known exploited", fmt(ui.items.count { it.kev > 0 }), e.critical.fg, Modifier.weight(1f), footnote = "of ${fmt(ui.items.size)} loaded")
                }
            }
            ui.error?.let { item { ErrorState(it, vm::refresh) } }
            if (ui.items.isEmpty() && !ui.loading && ui.error == null) item { EmptyState("No vulnerable applications.") }
            items(ui.items, key = { it.name + "|" + it.version }) { AppCard(it) }
            item { MoreButton(ui.items.size < ui.total, ui.loadingMore, vm::loadMore) }
        }
    }
}

@Composable
private fun AppCard(a: VulnApp) {
    val e = Eagle.colors
    Card(Modifier.fillMaxWidth().interactive(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, if (a.kev > 0) e.critical.border else e.border)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (a.worstSeverity.isNotEmpty()) SeverityChip(a.worstSeverity, short = true)
                if (a.kev > 0) TagChip("KEV ${a.kev}", e.critical.fg, mono = true)
                Text("", Modifier.weight(1f))
                if (a.maxCvss > 0) Text("CVSS %.1f".format(a.maxCvss), style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(a.name.ifEmpty { "—" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (a.version.isNotEmpty()) MonoPill(a.version)
                MonoPill("${fmt(a.cves)} CVES", e.warning)
                MonoPill("${fmt(a.hosts)} HOSTS", MaterialTheme.colorScheme.secondary)
            }
            Text("${fmt(a.open)} open · ${fmt(a.patched)} patched", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ───────────────────────── Scan activity ─────────────────────────

data class ScansUi(val scans: List<VulnScan> = emptyList(), val loading: Boolean = true, val error: String? = null)

class ScansViewModel(private val app: EagleEyeApp, private val host: String?) : ViewModel() {
    private val _ui = MutableStateFlow(ScansUi())
    val ui: StateFlow<ScansUi> = _ui
    private var job: kotlinx.coroutines.Job? = null
    init { refresh() }
    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true, error = null)
            try { _ui.value = ScansUi(VulnExtraParser.scans(app.api.vulns.scans(host).use { it.string() }).distinctBy { listOf(it.agentId, it.scannedAt, it.hostname) }, loading = false) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _ui.value = _ui.value.copy(loading = false, error = errorMessage(e)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScansScreen(app: EagleEyeApp, host: String?) {
    val vm: ScansViewModel = viewModel(key = "scans-${host.orEmpty()}", factory = viewModelFactory { initializer { ScansViewModel(app, host) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    AutoRefresh { vm.refresh() }
    val e = Eagle.colors
    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(16.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiCard("Recent scans", fmt(ui.scans.size), MaterialTheme.colorScheme.primary, Modifier.weight(1f), footnote = "Most recent across hosts")
                    KpiCard("Changed", fmt(ui.scans.count { it.changed }), e.warning, Modifier.weight(1f), footnote = "software changed since last scan")
                }
            }
            ui.error?.let { item { ErrorState(it, vm::refresh) } }
            if (ui.scans.isEmpty() && !ui.loading && ui.error == null) item { EmptyState("No vulnerability scans have run yet.") }
            items(ui.scans, key = { it.agentId + "|" + it.scannedAt + "|" + it.hostname }) { ScanCard(it) }
        }
    }
}

@Composable
private fun ScanCard(s: VulnScan) {
    val e = Eagle.colors
    Card(Modifier.fillMaxWidth().interactive(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(s.hostname.ifEmpty { s.agentId.ifEmpty { "—" } }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${fmt(s.softwareCount)} packages scanned", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (s.scannedAt.isNotEmpty()) Text(ago(s.scannedAt), style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (s.trigger.isNotEmpty()) TagChip(s.trigger.replaceFirstChar { it.uppercase() }, MaterialTheme.colorScheme.primary)
                if (s.changed) TagChip("Changed", e.warning)
            }
        }
    }
}

// ───────────────────────── Findings insights: vulnerability timeline and top hosts ─────────────────────────

data class InsightsUi(val timeline: List<com.forensiccybertech.eagleye.data.TimelinePoint> = emptyList(), val hosts: List<com.forensiccybertech.eagleye.data.TopHost> = emptyList(),
    val loading: Boolean = true, val error: String? = null)

class InsightsViewModel(private val app: EagleEyeApp, private val host: String?) : ViewModel() {
    private val _ui = MutableStateFlow(InsightsUi())
    val ui: StateFlow<InsightsUi> = _ui
    init { refresh() }
    fun refresh() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true, error = null)
            try {
                val t = com.forensiccybertech.eagleye.data.ConsoleParser.vulnTimeline(app.api.vulns.timeline(host).use { it.string() })
                val h = runCatching { com.forensiccybertech.eagleye.data.ConsoleParser.topHosts(app.api.vulns.topHosts(host).use { it.string() }) }.getOrDefault(emptyList())
                _ui.value = InsightsUi(t, h, loading = false)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _ui.value = _ui.value.copy(loading = false, error = errorMessage(e)) }
        }
    }
}

@Composable
fun VulnInsights(app: EagleEyeApp, host: String?) {
    val vm: InsightsViewModel = viewModel(key = "insights-${host.orEmpty()}", factory = viewModelFactory { initializer { InsightsViewModel(app, host) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    AutoRefresh { vm.refresh() }
    val e = Eagle.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ui.error?.let { com.forensiccybertech.eagleye.ui.components.ErrorState(it, vm::refresh) }
        if (ui.timeline.isNotEmpty()) com.forensiccybertech.eagleye.ui.components.SectionCard(
            "Vulnerability timeline", subtitle = "New vulnerabilities discovered, last ${ui.timeline.size} days",
            trailing = { MonoPill(fmt(ui.timeline.sumOf { it.count })) },
        ) {
            com.forensiccybertech.eagleye.ui.components.BarList(
                ui.timeline.takeLast(14).map { com.forensiccybertech.eagleye.data.NameCount(it.label.take(10), it.count) }, MaterialTheme.colorScheme.primary, max = 14)
        }
        if (ui.hosts.isNotEmpty()) com.forensiccybertech.eagleye.ui.components.SectionCard("Top hosts by exposure", subtitle = "Hosts with the highest vulnerability exposure", accent = e.critical.fg) {
            ui.hosts.take(8).forEach { h ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(h.hostname.ifEmpty { "—" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${fmt(h.totalCves)} CVEs · ${fmt(h.exploitable)} exploitable", style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (h.maxCvss > 0) MonoPill("CVSS %.1f".format(h.maxCvss), if (h.maxCvss >= 9) e.critical.fg else if (h.maxCvss >= 7) e.high.fg else e.warning)
                }
            }
        }
    }
}
