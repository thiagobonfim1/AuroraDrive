package app.aurora.drive

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.aurora.drive.data.AppEntry
import app.aurora.drive.data.AppRepository
import app.aurora.drive.data.ButtonColorApplier
import app.aurora.drive.data.ButtonColorLearner
import app.aurora.drive.data.ButtonColorSource
import app.aurora.drive.data.DiagnosticReport
import app.aurora.drive.data.EditorServer
import app.aurora.drive.data.HeadlightDetector
import app.aurora.drive.data.HeadlightMonitor
import app.aurora.drive.data.ColorMatch
import app.aurora.drive.data.HeadlightSource
import app.aurora.drive.data.SnapshotReport
import app.aurora.drive.data.LightSensorMonitor
import app.aurora.drive.data.MediaRepository
import app.aurora.drive.data.SettingsStore
import app.aurora.drive.data.WeatherRepository
import app.aurora.drive.data.WidgetHostManager
import app.aurora.drive.data.WeatherState
import app.aurora.drive.service.AppVisibility
import app.aurora.drive.service.BootStartService
import app.aurora.drive.service.ForegroundGuard
import app.aurora.drive.service.WakeMonitorService
import androidx.compose.ui.graphics.toArgb
import app.aurora.drive.ui.theme.ThemeMode
import app.aurora.drive.ui.theme.accentColor
import app.aurora.drive.ui.theme.isValidAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado dos requisitos para o launcher funcionar bem (mostrado em Ajustes). */
data class Diagnostics(
    val isDefaultHome: Boolean = false,
    val canOverlay: Boolean = false,
    val locationGranted: Boolean = false,
    val usageAccess: Boolean = false,
    val canWriteSettings: Boolean = false,
)

/** Estado do editor no celular (mostrado em Ajustes). */
data class EditorUi(
    val running: Boolean = false,
    val urls: List<String> = emptyList(),
    val pin: String = "",
    val error: Boolean = false,
)

enum class ExportStatus { NONE, OK, ERROR, NO_PICKER }

/** Passos do assistente que aprende o sinal do farol. */
enum class CalStep { CLOSED, INTRO, OFF1, ON, OFF2, RESULT }

/** Passos do assistente que aprende onde a central guarda a cor dos botões (app "Cor"). */
enum class ColorStep { CLOSED, INTRO, RED, GREEN, BLUE, RESULT }

data class ColorLearnUi(
    val step: ColorStep = ColorStep.CLOSED,
    val busy: Boolean = false,
    val match: ColorMatch? = null,
)

data class CalibrationUi(
    val step: CalStep = CalStep.CLOSED,
    val busy: Boolean = false,
    val candidates: List<HeadlightDetector.Candidate> = emptyList(),
)

class LauncherViewModel(app: Application) : AndroidViewModel(app) {

    private val appRepo = AppRepository(app)
    private val settings = SettingsStore(app)
    private val weatherRepo = WeatherRepository(app)
    val media = MediaRepository(app)
    val widgets = WidgetHostManager(app)
    private val light = LightSensorMonitor(app)
    private val headlight = HeadlightMonitor(app)
    private val headlightDetector = HeadlightDetector(app)

    /** Versão instalada, para conferir se a atualização foi aplicada. */
    val versionText: String = runCatching { appRepo.installedVersion() }.getOrDefault("?")

    private val _allApps = MutableStateFlow<List<AppEntry>>(emptyList())
    val allApps: StateFlow<List<AppEntry>> = _allApps.asStateFlow()

    /** Pacotes fixados na barra. Se o usuário nunca mexeu, usa um padrão sensato. */
    val dockPackages: StateFlow<List<String>> =
        combine(allApps, settings.dock) { all, saved -> saved ?: defaultDock(all) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val dock: StateFlow<List<AppEntry>> =
        combine(allApps, dockPackages) { all, pkgs ->
            pkgs.mapNotNull { p -> all.firstOrNull { it.packageName == p } }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Incrementa a cada toque no HOME; a UI usa para fechar gaveta e ajustes. */
    private val _homeTick = MutableStateFlow(0)
    val homeTick: StateFlow<Int> = _homeTick.asStateFlow()

    // ---------- Partida automática ----------
    val startupEnabled: StateFlow<Boolean> =
        settings.startupEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val startupSlots: StateFlow<List<String>> =
        settings.startupSlots.stateIn(viewModelScope, SharingStarted.Eagerly, listOf("", ""))

    fun setStartupEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setStartupEnabled(enabled) }
    }

    fun setStartupApp(slot: Int, packageName: String?) {
        viewModelScope.launch {
            val slots = startupSlots.value.toMutableList()
            slots[slot] = packageName.orEmpty()
            settings.setStartupSlots(slots)
        }
    }

    fun runStartupNow() {
        // Os apps de partida cobrem o launcher de propósito: a vigilância não deve trazê-lo de volta.
        AppVisibility.intentionalAway = true
        appRepo.launchAll(startupSlots.value.filter { it.isNotBlank() })
    }

    /**
     * Roda uma vez por reinício do sistema (contador de boot do Android).
     * Como o launcher é o app de tela inicial, ele já está em primeiro plano nesse momento,
     * o que permite abrir os outros apps sem o bloqueio do Android.
     */
    private suspend fun runStartupIfNeeded() {
        val boot = Settings.Global.getInt(
            getApplication<Application>().contentResolver, Settings.Global.BOOT_COUNT, -1
        )
        if (boot == -1 || boot == settings.lastBootCount.first()) return
        settings.setLastBootCount(boot)
        if (settings.startupEnabled.first()) runStartupNow()
    }

    // ---------- Clima ----------
    private val _weather = MutableStateFlow(WeatherState())
    val weather: StateFlow<WeatherState> = _weather.asStateFlow()
    private var weatherJob: Job? = null

    fun refreshWeather(force: Boolean = false) {
        if (weatherJob?.isActive == true) return
        weatherJob = viewModelScope.launch {
            val now = System.currentTimeMillis()
            val current = _weather.value
            if (!force && current.tempC != null && now - current.updatedAt < WEATHER_TTL_MS) return@launch

            val loc = weatherRepo.lastKnownLocation()
            val coords = if (loc != null) {
                settings.setLastLocation("${loc.latitude},${loc.longitude}")
                loc.latitude to loc.longitude
            } else {
                parseLocation(settings.lastLocation.first()) ?: return@launch
            }
            weatherRepo.fetch(coords.first, coords.second)?.let { fresh ->
                _weather.value = fresh
                settings.setWeatherCache(fresh.encode())
            }
        }
    }

    fun onLocationResult() {
        refreshDiagnostics()
        refreshWeather(force = true)
    }

    private fun parseLocation(raw: String?): Pair<Double, Double>? {
        val parts = raw?.split(',') ?: return null
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        return lat to lon
    }


    // ---------- Abrir ao ligar ----------
    val forceHome: StateFlow<Boolean> =
        settings.forceHome.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val forceHomeDelay: StateFlow<Int> =
        settings.forceHomeDelay.stateIn(viewModelScope, SharingStarted.Eagerly, 5)

    val eventLog: StateFlow<List<String>> =
        settings.eventLog.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setForceHome(enabled: Boolean) {
        viewModelScope.launch { settings.setForceHome(enabled) }
        if (enabled) WakeMonitorService.start(getApplication<Application>()) else WakeMonitorService.stop(getApplication<Application>())
    }

    fun setForceHomeDelay(seconds: Int) {
        viewModelScope.launch { settings.setForceHomeDelay(seconds.coerceIn(0, 30)) }
    }

    val pauseUntil: StateFlow<Long> =
        settings.pauseUntil.stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    /** Para instalar atualizações ou mexer em outros apps sem o launcher interferir. */
    fun pauseAutoOpen() {
        viewModelScope.launch { settings.setPauseUntil(System.currentTimeMillis() + 10 * 60_000L) }
    }

    fun resumeAutoOpen() {
        viewModelScope.launch { settings.setPauseUntil(0L) }
    }

    /** Mesmo caminho usado ao ligar: abra outro app e aguarde o launcher voltar sozinho. */
    fun testForceHome() {
        runCatching {
            getApplication<Application>().startService(
                Intent(getApplication<Application>(), BootStartService::class.java)
                    .putExtra(BootStartService.EXTRA_TEST, true)
            )
        }
    }

    // ---------- Relatório de diagnóstico ----------
    private val _exportStatus = MutableStateFlow(ExportStatus.NONE)
    val exportStatus: StateFlow<ExportStatus> = _exportStatus.asStateFlow()

    fun buildReport(): String = DiagnosticReport.build(
        context = getApplication<Application>(),
        version = versionText,
        config = listOf(
            "Trazer para frente ao ligar: ${forceHome.value} (atraso ${forceHomeDelay.value} s)",
            "Partida automática: ${startupEnabled.value}; apps=${startupSlots.value}",
            "Tema: ${themeMode.value} / ${accentId.value}",
            "Barra de apps: ${dockPackages.value}",
            "Cor dos botões: ${buttonColorSource.value?.id ?: "nao aprendida"} (${buttonColorSource.value?.fmt ?: "-"}); sincronizar=${syncButtonColor.value}",
            "Farol: ${headlightSource.value?.id ?: "nao calibrado"} (ligado=${headlightSource.value?.onValue ?: "-"}); estado agora=${lightsOn.value}",
        ),
        events = eventLog.value,
        apps = allApps.value,
        extra = headlightReport.value + "\n" + colorReport.value,
    )

    fun exportReport(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                        ?: error("sem saída")
                    out.use { it.write(buildReport().toByteArray(Charsets.UTF_8)) }
                }.isSuccess
            }
            _exportStatus.value = if (ok) ExportStatus.OK else ExportStatus.ERROR
        }
    }

    fun onExportUnavailable() {
        _exportStatus.value = ExportStatus.NO_PICKER
    }

    // ---------- Widgets de outros apps ----------
    val widgetIds: StateFlow<List<Int>> =
        settings.widgetIds.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun addWidget(id: Int) {
        viewModelScope.launch { settings.setWidgetIds(widgetIds.value + id) }
    }

    fun removeWidget(id: Int) {
        widgets.delete(id)
        viewModelScope.launch {
            settings.setWidgetIds(widgetIds.value - id)
            settings.setWidgetSizes(widgetSizes.value - id)
        }
    }

    val widgetSizes: StateFlow<Map<Int, Pair<Int, Int>>> =
        settings.widgetSizes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun setWidgetSize(id: Int, cellsW: Int, cellsH: Int) {
        viewModelScope.launch {
            val size = cellsW.coerceIn(1, 24) to cellsH.coerceIn(1, 24)
            settings.setWidgetSizes(widgetSizes.value + (id to size))
        }
    }

    /** Grade (colunas, linhas) escolhida pelo usuário; null = usa a sugerida para o tamanho da tela. */
    val widgetGrid: StateFlow<Pair<Int, Int>?> =
        settings.widgetGrid.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setWidgetGrid(cols: Int, rows: Int) {
        viewModelScope.launch { settings.setWidgetGrid(cols.coerceIn(1, 24), rows.coerceIn(1, 12)) }
    }

    fun moveWidget(id: Int, delta: Int) {
        val list = widgetIds.value.toMutableList()
        val from = list.indexOf(id)
        val to = from + delta
        if (from < 0 || to < 0 || to >= list.size) return
        list.add(to, list.removeAt(from))
        viewModelScope.launch { settings.setWidgetIds(list) }
    }

    // ---------- Cor dos botões da central (app "Cor") ----------
    val headlightReport: StateFlow<String> =
        settings.headlightReport.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val colorReport: StateFlow<String> =
        settings.colorReport.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    val buttonColorSource: StateFlow<ButtonColorSource?> =
        combine(settings.buttonColorId, settings.buttonColorFmt) { id, fmt ->
            if (id != null && fmt != null) ButtonColorSource(id, fmt) else null
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val syncButtonColor: StateFlow<Boolean> =
        settings.buttonColorSync.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _colorLearn = MutableStateFlow(ColorLearnUi())
    val colorLearn: StateFlow<ColorLearnUi> = _colorLearn.asStateFlow()
    private val colorSnaps = mutableListOf<Map<String, String>>()

    fun openColorApp() = launch(COLOR_APP_PACKAGE)

    fun startColorLearning() {
        colorSnaps.clear()
        _colorLearn.value = ColorLearnUi(step = ColorStep.INTRO)
    }

    fun cancelColorLearning() {
        _colorLearn.value = ColorLearnUi()
    }

    fun colorLearningNext() {
        val ui = _colorLearn.value
        if (ui.busy) return
        when (ui.step) {
            ColorStep.INTRO -> _colorLearn.value = ui.copy(step = ColorStep.RED)
            ColorStep.RED, ColorStep.GREEN, ColorStep.BLUE -> viewModelScope.launch {
                _colorLearn.value = ui.copy(busy = true)
                colorSnaps.add(headlightDetector.snapshot())
                if (ui.step != ColorStep.BLUE) {
                    _colorLearn.value = ColorLearnUi(step = if (ui.step == ColorStep.RED) ColorStep.GREEN else ColorStep.BLUE)
                } else {
                    val match = ButtonColorLearner.find(colorSnaps[0], colorSnaps[1], colorSnaps[2])
                    val summary = SnapshotReport.build(
                        "Aprendizagem da cor dos botões (vermelho / verde / azul no app Cor):",
                        listOf("vermelho", "verde", "azul"),
                        colorSnaps.toList(),
                    ) + "  Formato de cor reconhecido: " +
                        (match?.let { "${it.id} (${it.kind}) ${it.red} | ${it.green} | ${it.blue}" } ?: "nenhum") + "\n"
                    settings.setColorReport(summary)
                    _colorLearn.value = ColorLearnUi(step = ColorStep.RESULT, match = match)
                }
            }
            else -> Unit
        }
    }

    fun confirmColorMatch() {
        val match = _colorLearn.value.match ?: return
        viewModelScope.launch {
            settings.setButtonColor(match.id, match.fmt)
            settings.setButtonColorSync(true)
        }
        cancelColorLearning()
    }

    fun setSyncButtonColor(enabled: Boolean) {
        viewModelScope.launch { settings.setButtonColorSync(enabled) }
    }

    fun forgetButtonColor() {
        viewModelScope.launch { settings.clearButtonColor() }
    }

    fun applyButtonColorNow() {
        val source = buttonColorSource.value ?: return
        viewModelScope.launch { applyButtonColor(source) }
    }

    private suspend fun applyButtonColor(source: ButtonColorSource) {
        val rgb = accentColor(accentId.value).toArgb() and 0xFFFFFF
        val result = withContext(Dispatchers.IO) {
            ButtonColorApplier.apply(getApplication<Application>(), source, rgb)
        }
        settings.appendEvent("cor|${System.currentTimeMillis()}|$result")
    }

    // ---------- Aparência (tema) ----------
    val themeMode: StateFlow<ThemeMode> =
        settings.themeMode.map { ThemeMode.from(it) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.DARK)

    val accentId: StateFlow<String> =
        settings.accent.map { if (isValidAccent(it)) it!! else "cyan" }
            .stateIn(viewModelScope, SharingStarted.Eagerly, "cyan")

    /** Sem sensor de luz, o modo automático cai para horário (escuro das 18h às 6h). */
    private val clockNight: Flow<Boolean> = flow {
        while (true) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            emit(hour < 6 || hour >= 18)
            delay(60_000)
        }
    }

    /** Sinal do farol aprendido na calibragem (null = ainda não calibrado). */
    val headlightSource: StateFlow<HeadlightSource?> =
        combine(settings.headlightId, settings.headlightOn) { id, on ->
            if (id != null && on != null) HeadlightSource(id, on) else null
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** true = farol ligado, false = desligado, null = sem calibragem ou sem leitura. */
    val lightsOn: StateFlow<Boolean?> = headlight.lightsOn

    /** Automático: farol (se calibrado) > sensor de luz > horário. */
    val isDark: StateFlow<Boolean> =
        combine(themeMode, headlight.lightsOn, light.isDark, clockNight) { mode, lights, sensorDark, nightByClock ->
            when (mode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.AUTO -> lights ?: sensorDark ?: nightByClock
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    // ---------- Calibragem do farol ----------
    private val _calibration = MutableStateFlow(CalibrationUi())
    val calibration: StateFlow<CalibrationUi> = _calibration.asStateFlow()
    private var snapOff1: Map<String, String> = emptyMap()
    private var snapOn: Map<String, String> = emptyMap()

    fun startCalibration() {
        _calibration.value = CalibrationUi(step = CalStep.INTRO)
    }

    fun cancelCalibration() {
        _calibration.value = CalibrationUi()
    }

    fun calibrationNext() {
        val ui = _calibration.value
        if (ui.busy) return
        when (ui.step) {
            CalStep.INTRO -> _calibration.value = ui.copy(step = CalStep.OFF1)
            CalStep.OFF1 -> viewModelScope.launch {
                _calibration.value = ui.copy(busy = true)
                snapOff1 = headlightDetector.snapshot()
                _calibration.value = CalibrationUi(step = CalStep.ON)
            }
            CalStep.ON -> viewModelScope.launch {
                _calibration.value = ui.copy(busy = true)
                snapOn = headlightDetector.snapshot()
                _calibration.value = CalibrationUi(step = CalStep.OFF2)
            }
            CalStep.OFF2 -> viewModelScope.launch {
                _calibration.value = ui.copy(busy = true)
                val off2 = headlightDetector.snapshot()
                val found = headlightDetector.candidates(snapOff1, snapOn, off2)
                val summary = SnapshotReport.build(
                    "Calibragem do farol (desligado / ligado / desligado):",
                    listOf("desligado", "ligado", "desligado2"),
                    listOf(snapOff1, snapOn, off2),
                ) + "  Candidatos: " + (found.take(6).joinToString("; ") {
                    "${it.id} ${it.offValue}->${it.onValue}" + if (it.reverted) "" else " (nao voltou)"
                }.ifBlank { "nenhum" }) + "\n"
                settings.setHeadlightReport(summary)
                _calibration.value = CalibrationUi(step = CalStep.RESULT, candidates = found)
            }
            else -> Unit
        }
    }

    fun chooseHeadlight(candidate: HeadlightDetector.Candidate) {
        viewModelScope.launch { settings.setHeadlight(candidate.id, candidate.onValue) }
        cancelCalibration()
    }

    fun clearHeadlight() {
        viewModelScope.launch { settings.clearHeadlight() }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode.name) }
    }

    fun setAccent(id: String) {
        if (!isValidAccent(id)) return
        viewModelScope.launch { settings.setAccent(id) }
    }

    // ---------- Editor no celular ----------
    private val _editor = MutableStateFlow(EditorUi())
    val editor: StateFlow<EditorUi> = _editor.asStateFlow()
    private var editorServer: EditorServer? = null
    private var editorTimeout: Job? = null

    fun startEditor() {
        viewModelScope.launch {
            stopEditorInternal()
            val pin = (SecureRandom().nextInt(9000) + 1000).toString()
            val server = EditorServer(
                scope = viewModelScope,
                pin = pin,
                loadPage = { getApplication<Application>().assets.open("editor.html").use { it.readBytes() } },
                getState = { buildEditorState() },
                getReport = { buildReport() },
                getApk = { pkg -> readSystemApk(pkg) },
                applyState = { raw -> applyEditorState(raw) },
            )
            val port = server.start(EDITOR_PORTS)
            if (port < 0) {
                _editor.value = EditorUi(error = true)
                return@launch
            }
            editorServer = server
            val urls = EditorServer.localAddresses().map { "http://$it:$port" }
            _editor.value = EditorUi(running = true, urls = urls, pin = pin)
            editorTimeout = launch {
                delay(EDITOR_TIMEOUT_MS)
                stopEditor()
            }
        }
    }

    fun stopEditor() = stopEditorInternal()

    private fun stopEditorInternal() {
        editorTimeout?.cancel()
        editorTimeout = null
        editorServer?.stop()
        editorServer = null
        _editor.value = EditorUi()
    }

    /**
     * APK de um app DE SISTEMA da central (por exemplo, o app Cor), para estudar como ele fala com a placa do
     * carro. Só apps de fábrica, com limite de tamanho; o servidor exige o PIN e só roda com o editor ligado.
     */
    @Suppress("DEPRECATION")
    private fun readSystemApk(pkg: String): ByteArray? = runCatching {
        val info = getApplication<Application>().packageManager.getApplicationInfo(pkg, 0)
        val system = (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
        val file = java.io.File(info.sourceDir)
        if (system && file.length() in 1L..MAX_APK_BYTES) file.readBytes() else null
    }.getOrNull()

    private fun buildEditorState(): String {
        val appsJson = JSONArray()
        allApps.value.forEach { appsJson.put(JSONObject().put("p", it.packageName).put("l", it.label)) }
        return JSONObject()
            .put("version", 1)
            .put("apps", appsJson)
            .put("dock", JSONArray(dockPackages.value))
            .put("startupEnabled", startupEnabled.value)
            .put("startup", JSONArray(startupSlots.value))
            .put("themeMode", themeMode.value.name)
            .put("accent", accentId.value)
            .toString()
    }

    /** Aceita tanto o estado do editor quanto um arquivo de backup (mesmo formato). */
    private suspend fun applyEditorState(raw: String): Boolean = try {
        val o = JSONObject(raw)
        if (o.has("dock")) {
            val a = o.getJSONArray("dock")
            settings.setDock(List(a.length()) { a.getString(it) }.filter { it.isNotBlank() }.take(MAX_DOCK))
        }
        if (o.has("startup")) {
            val a = o.getJSONArray("startup")
            settings.setStartupSlots(List(2) { i -> if (i < a.length()) a.optString(i, "") else "" })
        }
        if (o.has("startupEnabled")) settings.setStartupEnabled(o.getBoolean("startupEnabled"))
        if (o.has("themeMode")) settings.setThemeMode(ThemeMode.from(o.getString("themeMode")).name)
        if (o.has("accent") && isValidAccent(o.getString("accent"))) settings.setAccent(o.getString("accent"))
        true
    } catch (_: Exception) {
        false
    }

    // ---------- Diagnóstico ----------
    private val _diagnostics = MutableStateFlow(Diagnostics())
    val diagnostics: StateFlow<Diagnostics> = _diagnostics.asStateFlow()

    private fun refreshDiagnostics() {
        _diagnostics.value = Diagnostics(
            isDefaultHome = appRepo.isDefaultHome(),
            canOverlay = Settings.canDrawOverlays(getApplication<Application>()),
            locationGranted = weatherRepo.hasLocationPermission(),
            usageAccess = ForegroundGuard.hasUsageAccess(getApplication<Application>()),
            canWriteSettings = Settings.System.canWrite(getApplication<Application>()),
        )
    }

    init {
        // Liga o sensor de luz só quando o tema está em "Automático".
        viewModelScope.launch {
            themeMode.collect { if (it == ThemeMode.AUTO) light.start() else light.stop() }
        }
        // Mantém a cor dos botões da central igual à cor de destaque, se o usuário ativou.
        viewModelScope.launch {
            combine(accentId, buttonColorSource, syncButtonColor) { _, source, sync -> if (sync) source else null }
                .collect { source -> if (source != null) applyButtonColor(source) }
        }
        // Lê o sinal do farol só quando o tema está em "Automático" e a central foi calibrada.
        viewModelScope.launch {
            combine(themeMode, headlightSource) { mode, source -> if (mode == ThemeMode.AUTO) source else null }
                .collect { source -> if (source != null) headlight.start(viewModelScope, source) else headlight.stop() }
        }
        // Mostra o último clima salvo imediatamente (útil quando a central está sem internet).
        viewModelScope.launch {
            settings.weatherCache.first()?.let(WeatherState::decode)?.let { cached ->
                if (_weather.value.tempC == null) _weather.value = cached
            }
        }
    }

    fun onResume() {
        // O monitor precisa estar rodando para perceber quando a central acorda.
        if (forceHome.value) WakeMonitorService.start(getApplication<Application>())
        viewModelScope.launch {
            _allApps.value = appRepo.loadApps()
            runStartupIfNeeded()
        }
        media.refresh()
        refreshDiagnostics()
        refreshWeather()
    }

    fun onHomePressed() = _homeTick.update { it + 1 }

    fun launch(packageName: String) {
        AppVisibility.intentionalAway = true
        AppVisibility.lastUserLaunch = System.currentTimeMillis()
        appRepo.launch(packageName)
    }

    fun toggleDock(packageName: String) {
        viewModelScope.launch {
            val current = dockPackages.value.toMutableList()
            if (!current.remove(packageName)) {
                if (current.size >= MAX_DOCK) current.removeAt(0)
                current.add(packageName)
            }
            settings.setDock(current)
        }
    }

    private fun defaultDock(all: List<AppEntry>): List<String> {
        if (all.isEmpty()) return emptyList()
        val installed = all.map { it.packageName }.toSet()
        val preferred = PREFERRED_DEFAULTS.filter { it in installed }
        return (preferred.ifEmpty { all.map { it.packageName } }).take(MAX_DOCK)
    }

    override fun onCleared() {
        stopEditorInternal()
        light.stop()
        headlight.stop()
        media.stop()
        super.onCleared()
    }

    companion object {
        const val MAX_DOCK = 6
        private const val COLOR_APP_PACKAGE = "com.tw.color"
        private const val MAX_APK_BYTES = 40L * 1024 * 1024
        private const val WEATHER_TTL_MS = 30 * 60 * 1000L
        private const val EDITOR_TIMEOUT_MS = 10 * 60 * 1000L
        private val EDITOR_PORTS = listOf(8080, 8765, 8899)
        private val PREFERRED_DEFAULTS = listOf(
            "com.google.android.apps.maps",
            "com.waze",
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "com.google.android.youtube",
            "com.android.dialer",
            "com.google.android.dialer",
        )
    }
}
