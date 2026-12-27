package com.yourstudy.fufu.demo.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.config.MuffinConfigRepo
import com.yourstudy.fufu.demo.data.image.ImageFinder as DataImageFinder
import com.yourstudy.fufu.demo.data.input.AutoInputService
import com.yourstudy.fufu.demo.data.ocr.OCREngine
import com.yourstudy.fufu.demo.data.overlay.FloatingWindowService
import com.yourstudy.fufu.demo.data.screencap.MediaProjectionService
import com.yourstudy.fufu.demo.data.screencap.ScreenCaptureHelper
import com.yourstudy.fufu.demo.data.update.ApkDownloadResult
import com.yourstudy.fufu.demo.data.update.AppUpdater
import com.yourstudy.fufu.demo.data.update.HotfixApplyResult
import com.yourstudy.fufu.demo.data.update.HotfixCheckResult
import com.yourstudy.fufu.demo.data.update.HotfixManager
import com.yourstudy.fufu.demo.data.update.HotfixManifest
import com.yourstudy.fufu.demo.data.update.HotfixMeta
import com.yourstudy.fufu.demo.data.update.ReleaseAsset
import com.yourstudy.fufu.demo.data.update.ReleaseCheckResult
import com.yourstudy.fufu.demo.data.update.ReleaseInfo
import com.yourstudy.fufu.demo.data.update.UpdateConstants
import com.yourstudy.fufu.demo.script.ImageFinderImpl
import java.io.File
import com.yourstudy.fufu.demo.script.InputSimulatorImpl
import com.yourstudy.fufu.demo.script.OCREngineImpl
import com.yourstudy.fufu.demo.script.SampleScripts
import com.yourstudy.fufu.demo.script.ScreenCaptureImpl
import com.yourstudy.fufu.demo.script.ScriptEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CaptureUiState(
    val bitmap: Bitmap? = null,
    val ocrText: String = "",
    val findResult: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val ocrReady: Boolean = false,
    val inputServiceReady: Boolean = false,
    val projectionReady: Boolean = false
)

data class UpdateUiState(
    val installedVersionCode: Int = 0,
    val installedVersionName: String = "0.0.0",
    val activeHotfix: HotfixMeta? = null,
    val checking: Boolean = false,
    val apkStatusText: String = "尚未检查更新",
    val hotfixStatusText: String = "尚未检查资源补丁",
    val availableRelease: ReleaseInfo? = null,
    val availableApkAsset: ReleaseAsset? = null,
    val availableSha256Asset: ReleaseAsset? = null,
    val availableHotfix: HotfixManifest? = null,
    val downloadingApk: Boolean = false,
    val apkProgress: Int = 0,
    val readyApkFile: File? = null,
    val applyingHotfix: Boolean = false,
    val hotfixProgress: Int = 0,
    val errorMessage: String? = null,
    val releasePageUrl: String = UpdateConstants.LATEST_RELEASE_PAGE
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val _uiState = MutableStateFlow(CaptureUiState())
    val uiState: StateFlow<CaptureUiState> = _uiState.asStateFlow()

    private val captureHelper = ScreenCaptureHelper(app)
    private val ocrEngine = OCREngine(app)
    private val dataImageFinder = DataImageFinder(app)
    private val appUpdater = AppUpdater(app)
    private val hotfixManager = HotfixManager.get(app)

    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    sealed class UpdateAction {
        data class RequestInstallUnknownApps(val intent: Intent) : UpdateAction()
        data class LaunchApkInstaller(val intent: Intent) : UpdateAction()
    }

    private val _updateAction = MutableStateFlow<UpdateAction?>(null)
    val updateAction: StateFlow<UpdateAction?> = _updateAction.asStateFlow()

    private var pendingInstallAfterPermission = false
    private var updateJob: Job? = null

    sealed class RunAction {
        data object RequestProjection : RunAction()
        data object RequestAccessibility : RunAction()
    }

    private val _runAction = MutableStateFlow<RunAction?>(null)
    val runAction: StateFlow<RunAction?> = _runAction.asStateFlow()

    // B2：等待投屏/无障碍授权返回后自动续跑
    private var pendingContinueAfterAuth = false

    // D4/B4：麦芬日常配置（DataStore 持久化 + 文本/数字输入草稿去抖）
    private val configRepo = MuffinConfigRepo(app)
    private val draftConfig = MutableStateFlow<MuffinConfig?>(null)
    private var saveDebounceJob: Job? = null
    private var lastScheduledAutoDaily: Boolean? = null

    val config: StateFlow<MuffinConfig> = combine(configRepo.flow, draftConfig) { persisted, draft ->
        draft ?: persisted
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MuffinConfig())

    // 日志流（受 enableDetailedLog 控制：关闭时不保留且不展示 DEBUG 日志）
    private val _rawLogs = MutableStateFlow<List<ScriptEngine.LogEntry>>(emptyList())
    val logs: StateFlow<List<ScriptEngine.LogEntry>> = combine(_rawLogs, config) { entries, cfg ->
        filterLogs(entries, cfg.enableDetailedLog)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun saveConfig(c: MuffinConfig) {
        val current = config.value
        val safe = MuffinConfig.sanitize(c)
        val textLikeOnlyChanged = safe.copy(
            shoutText = current.shoutText,
            shoutPrefix = current.shoutPrefix,
            shoutIntervalSec = current.shoutIntervalSec,
            hamsterBallMaxDiamonds = current.hamsterBallMaxDiamonds,
            guildWishItemName = current.guildWishItemName,
            enterShoutLine1 = current.enterShoutLine1,
            enterShoutLine2 = current.enterShoutLine2,
            enterShoutLine3 = current.enterShoutLine3,
            enterShoutLine4 = current.enterShoutLine4,
            prepTimeoutSec = current.prepTimeoutSec,
            battleTimeoutSec = current.battleTimeoutSec,
            githubMirrorPrefix = current.githubMirrorPrefix
        ) == current && (
            safe.shoutText != current.shoutText ||
                safe.shoutPrefix != current.shoutPrefix ||
                safe.shoutIntervalSec != current.shoutIntervalSec ||
                safe.hamsterBallMaxDiamonds != current.hamsterBallMaxDiamonds ||
                safe.guildWishItemName != current.guildWishItemName ||
                safe.enterShoutLine1 != current.enterShoutLine1 ||
                safe.enterShoutLine2 != current.enterShoutLine2 ||
                safe.enterShoutLine3 != current.enterShoutLine3 ||
                safe.enterShoutLine4 != current.enterShoutLine4 ||
                safe.prepTimeoutSec != current.prepTimeoutSec ||
                safe.battleTimeoutSec != current.battleTimeoutSec ||
                safe.githubMirrorPrefix != current.githubMirrorPrefix
            )
        val prevAutoDaily = lastScheduledAutoDaily ?: current.autoDaily

        if (!safe.enableDetailedLog && current.enableDetailedLog) {
            _rawLogs.update { filterLogs(it, enableDetailedLog = false) }
        }

        draftConfig.value = safe
        saveDebounceJob?.cancel()
        saveDebounceJob = viewModelScope.launch {
            if (textLikeOnlyChanged) delay(500)
            configRepo.save(safe)
            if (draftConfig.value == safe) draftConfig.value = null
        }

        // 只有 autoDaily 真正变化时才重排/取消 WorkManager（B2）
        if (safe.autoDaily != prevAutoDaily) {
            lastScheduledAutoDaily = safe.autoDaily
            if (safe.autoDaily) {
                com.yourstudy.fufu.demo.workers.DailyMuffinWorker.scheduleNext(getApplication())
                appendLocal("INFO", "已开启每天 05:30 自动跑日常")
            } else {
                com.yourstudy.fufu.demo.workers.DailyMuffinWorker.cancel(getApplication())
                appendLocal("INFO", "已关闭自动跑")
            }
        }
    }

    /**
     * B2 统一运行入口与自愈链：手动点击、悬浮窗运行、定时冷/热启全部汇入此处。
     * 缺投屏或无障碍时发一次性 RunAction 给 Activity 弹窗引导；均就绪则直奔执行。
     */
    fun requestRun(reason: String) {
        updateEnvState()
        if (!captureHelper.isBound) {
            pendingContinueAfterAuth = true
            MediaProjectionService.start(getApplication())
            appendLocal("INFO", "[$reason] 需要截屏授权 → 引导系统弹窗")
            _uiState.update {
                it.copy(error = "需要截屏授权：请在系统弹窗点『立即开始』，授权后自动续跑")
            }
            _runAction.value = RunAction.RequestProjection
            bringActivityToFrontIfNeeded(reason)
            return
        }
        if (!AutoInputService.isReady()) {
            pendingContinueAfterAuth = true
            appendLocal("INFO", "[$reason] 需要无障碍权限 → 引导系统设置")
            _uiState.update {
                it.copy(error = "需要无障碍服务：请在设置页开启 麦芬小助手，返回后自动续跑")
            }
            _runAction.value = RunAction.RequestAccessibility
            bringActivityToFrontIfNeeded(reason)
            return
        }
        pendingContinueAfterAuth = false
        appendLocal("INFO", "[$reason] 环境就绪 → 启动脚本")
        runTestScript(resetStall = true)
    }

    fun consumeUpdateAction() {
        _updateAction.value = null
    }

    fun refreshUpdateMetadata() {
        val (code, name) = appUpdater.getInstalledVersion()
        val meta = hotfixManager.getActiveMeta(code)
        _updateState.update {
            it.copy(
                installedVersionCode = code,
                installedVersionName = name,
                activeHotfix = meta
            )
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        if (_updateState.value.checking || _updateState.value.downloadingApk || _updateState.value.applyingHotfix) {
            return
        }
        updateJob = viewModelScope.launch {
            val (code, name) = appUpdater.getInstalledVersion()
            val mirror = config.value.githubMirrorPrefix
            val activeMeta = hotfixManager.getActiveMeta(code)
            _updateState.update {
                it.copy(
                    installedVersionCode = code,
                    installedVersionName = name,
                    activeHotfix = activeMeta,
                    checking = true,
                    errorMessage = null,
                    apkStatusText = "正在检查 GitHub 新版本...",
                    hotfixStatusText = "正在检查资源热补丁..."
                )
            }

            val releaseRes = appUpdater.checkLatestRelease()
            val hotfixRes = hotfixManager.checkManifest(code, mirrorPrefix = mirror)
            val refreshedMeta = hotfixManager.getActiveMeta(code)

            val apkStatus: String
            var availRelease: ReleaseInfo? = null
            var availApk: ReleaseAsset? = null
            var availSha: ReleaseAsset? = null
            var releasePage = UpdateConstants.LATEST_RELEASE_PAGE
            var err: String? = null

            when (releaseRes) {
                is ReleaseCheckResult.UpToDate -> {
                    apkStatus = "应用已是最新版本（v${releaseRes.currentVersion}）"
                }
                is ReleaseCheckResult.UpdateAvailable -> {
                    availRelease = releaseRes.release
                    availApk = releaseRes.apkAsset
                    availSha = releaseRes.sha256Asset
                    releasePage = releaseRes.release.htmlUrl
                    apkStatus = if (availApk != null) {
                        val sizeMb = availApk.sizeBytes / (1024.0 * 1024.0)
                        "发现新版本 ${releaseRes.release.tagName}（当前 v${releaseRes.currentVersion}，安装包约 %.1f MB）".format(sizeMb)
                    } else {
                        "发现新版本 ${releaseRes.release.tagName}（未匹配当前设备 ABI，请用浏览器下载）"
                    }
                }
                is ReleaseCheckResult.Error -> {
                    apkStatus = "检查应用版本失败"
                    if (!silent) err = releaseRes.message
                }
            }

            val hotfixStatus: String
            var availHotfix: HotfixManifest? = null
            when (hotfixRes) {
                HotfixCheckResult.NoHotfixPublished -> {
                    hotfixStatus = if (refreshedMeta != null) {
                        "暂无新资源补丁（当前 #${refreshedMeta.patchVersion}）"
                    } else {
                        "暂无可用资源补丁（使用内置资源）"
                    }
                }
                is HotfixCheckResult.UpToDate -> {
                    hotfixStatus = if (hotfixRes.activePatchVersion > 0) {
                        "资源补丁已是最新（#${hotfixRes.activePatchVersion}）"
                    } else {
                        "当前资源已是最新"
                    }
                }
                is HotfixCheckResult.IncompatibleBase -> {
                    hotfixStatus = "检测到补丁 #${hotfixRes.manifest.patchVersion}（需 build ${hotfixRes.manifest.baseVersionCode}，当前 build ${hotfixRes.installedVersionCode}）"
                }
                is HotfixCheckResult.Available -> {
                    availHotfix = hotfixRes.manifest
                    hotfixStatus = "发现资源热补丁 #${hotfixRes.manifest.patchVersion}" +
                        if (hotfixRes.manifest.note.isNotBlank()) "：${hotfixRes.manifest.note}" else ""
                }
                is HotfixCheckResult.Error -> {
                    hotfixStatus = "检查资源补丁失败"
                    if (!silent && err == null) err = hotfixRes.message
                }
            }

            _updateState.update {
                it.copy(
                    checking = false,
                    activeHotfix = refreshedMeta,
                    apkStatusText = apkStatus,
                    hotfixStatusText = hotfixStatus,
                    availableRelease = availRelease,
                    availableApkAsset = availApk,
                    availableSha256Asset = availSha,
                    availableHotfix = availHotfix,
                    releasePageUrl = releasePage,
                    errorMessage = err
                )
            }
        }
    }

    fun applyHotfix() {
        val manifest = _updateState.value.availableHotfix ?: return
        if (currentEngine?.state?.value == ScriptEngine.State.RUNNING ||
            currentEngine?.state?.value == ScriptEngine.State.PAUSED
        ) {
            _updateState.update { it.copy(errorMessage = "脚本运行中，请先停止后再应用资源补丁") }
            return
        }
        if (_updateState.value.applyingHotfix) return
        val (code, _) = appUpdater.getInstalledVersion()
        val mirror = config.value.githubMirrorPrefix
        viewModelScope.launch {
            _updateState.update {
                it.copy(applyingHotfix = true, hotfixProgress = 0, errorMessage = null, hotfixStatusText = "正在下载并校验资源补丁...")
            }
            when (
                val res = hotfixManager.downloadAndApply(
                    manifest = manifest,
                    installedVersionCode = code,
                    mirrorPrefix = mirror,
                    onProgress = { pct -> _updateState.update { st -> st.copy(hotfixProgress = pct) } }
                )
            ) {
                is HotfixApplyResult.Applied -> {
                    appendLocal("INFO", "已应用资源热补丁 #${res.meta.patchVersion}（${res.fileCount} 个文件）")
                    _updateState.update {
                        it.copy(
                            applyingHotfix = false,
                            hotfixProgress = 100,
                            activeHotfix = res.meta,
                            availableHotfix = null,
                            hotfixStatusText = "已应用资源补丁 #${res.meta.patchVersion}（${res.fileCount} 个文件，下次运行生效）"
                        )
                    }
                }
                is HotfixApplyResult.Failed -> {
                    _updateState.update {
                        it.copy(
                            applyingHotfix = false,
                            hotfixStatusText = "资源补丁应用失败",
                            errorMessage = res.message
                        )
                    }
                }
            }
        }
    }

    fun clearHotfix() {
        if (currentEngine?.state?.value == ScriptEngine.State.RUNNING ||
            currentEngine?.state?.value == ScriptEngine.State.PAUSED
        ) {
            _updateState.update { it.copy(errorMessage = "脚本运行中，请先停止后再清除热补丁") }
            return
        }
        hotfixManager.clearHotfix()
        appendLocal("INFO", "已清除本地热补丁，回退内置资源")
        _updateState.update {
            it.copy(
                activeHotfix = null,
                hotfixStatusText = "已清除本地热补丁，回退使用内置资源",
                errorMessage = null
            )
        }
    }

    fun downloadAndInstallUpdate() {
        val st = _updateState.value
        val ready = st.readyApkFile
        if (ready != null && ready.isFile && ready.length() > 0L) {
            launchInstallerOrRequestPermission(ready)
            return
        }
        val release = st.availableRelease ?: return
        val apkAsset = st.availableApkAsset ?: return
        if (st.downloadingApk) return

        val mirror = config.value.githubMirrorPrefix
        viewModelScope.launch {
            _updateState.update {
                it.copy(
                    downloadingApk = true,
                    apkProgress = 0,
                    errorMessage = null,
                    apkStatusText = "正在下载 ${release.tagName}..."
                )
            }
            when (
                val res = appUpdater.downloadAndVerifyApk(
                    release = release,
                    apkAsset = apkAsset,
                    sha256Asset = st.availableSha256Asset,
                    mirrorPrefix = mirror,
                    onProgress = { pct -> _updateState.update { cur -> cur.copy(apkProgress = pct) } }
                )
            ) {
                is ApkDownloadResult.Ready -> {
                    _updateState.update {
                        it.copy(
                            downloadingApk = false,
                            apkProgress = 100,
                            readyApkFile = res.apkFile,
                            apkStatusText = "${res.versionName} 下载并校验通过，准备安装"
                        )
                    }
                    launchInstallerOrRequestPermission(res.apkFile)
                }
                is ApkDownloadResult.Failed -> {
                    _updateState.update {
                        it.copy(
                            downloadingApk = false,
                            apkStatusText = "下载或校验未通过",
                            errorMessage = res.message
                        )
                    }
                }
            }
        }
    }

    private fun launchInstallerOrRequestPermission(apkFile: File) {
        if (!appUpdater.canInstallPackages()) {
            pendingInstallAfterPermission = true
            _updateState.update {
                it.copy(errorMessage = "请先允许『安装未知应用』权限，返回后将自动继续安装")
            }
            _updateAction.value = UpdateAction.RequestInstallUnknownApps(
                appUpdater.createInstallUnknownAppsIntent()
            )
            return
        }
        pendingInstallAfterPermission = false
        _updateAction.value = UpdateAction.LaunchApkInstaller(appUpdater.createInstallApkIntent(apkFile))
    }

    fun onInstallPermissionReturned() {
        val ready = _updateState.value.readyApkFile
        if (pendingInstallAfterPermission && appUpdater.canInstallPackages() && ready != null && ready.isFile) {
            pendingInstallAfterPermission = false
            _updateState.update { it.copy(errorMessage = null) }
            _updateAction.value = UpdateAction.LaunchApkInstaller(appUpdater.createInstallApkIntent(ready))
        }
    }

    fun consumeRunAction() {
        _runAction.value = null
    }

    fun onProjectionPermissionDenied() {
        pendingContinueAfterAuth = false
        _uiState.update { it.copy(loading = false, error = "未授予投屏权限，已取消自动续跑") }
    }

    fun onAccessibilityReturned() {
        updateEnvState()
        if (pendingContinueAfterAuth && AutoInputService.isReady()) {
            pendingContinueAfterAuth = false
            requestRun("无障碍授权续跑")
        }
    }

    private fun bringActivityToFrontIfNeeded(reason: String) {
        if (reason != "悬浮窗触发") return
        if (!FloatingWindowService.hasOverlayPermission(getApplication())) return
        try {
            val ctx = getApplication<Application>()
            val intent = Intent(ctx, com.yourstudy.fufu.demo.MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            }
            ctx.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    // 当前脚本引擎与日志订阅协程
    private var currentEngine: ScriptEngine? = null
    private var runJob: Job? = null
    private var logCollectJob: Job? = null

    init {
        viewModelScope.launch {
            ocrEngine.init()
            _uiState.update { it.copy(ocrReady = true) }
        }
        viewModelScope.launch {
            val initialCfg = configRepo.flow.first()
            lastScheduledAutoDaily = initialCfg.autoDaily
            refreshUpdateMetadata()
            withContext(Dispatchers.IO) {
                appUpdater.cleanupOldDownloads()
            }
            if (initialCfg.autoCheckUpdate) {
                checkForUpdates(silent = true)
            }
        }
        // 悬浮窗按钮回调（C 阶段 + B2 统一走 requestRun）
        FloatingWindowService.onRun = { requestRun("悬浮窗触发") }
        FloatingWindowService.onStop = { stopScript() }
        FloatingWindowService.onPause = { pauseScript() }
        FloatingWindowService.onResume = { resumeScript() }
    }

    private fun createScriptEngine(): ScriptEngine {
        // 恒为真实现，报错如实暴露
        val engine = ScriptEngine(
            context = getApplication(),
            capture = ScreenCaptureImpl(captureHelper),
            finder = ImageFinderImpl(getApplication()),
            input = InputSimulatorImpl,
            ocr = OCREngineImpl(ocrEngine)
        )
        // 订阅日志（主界面按 enableDetailedLog 过滤；透明 HUD 仅展示面向玩家的简洁状态）
        logCollectJob?.cancel()
        logCollectJob = viewModelScope.launch {
            engine.logs.collect { newLogs ->
                _rawLogs.value = filterLogs(newLogs, config.value.enableDetailedLog)
                val hudLines = com.yourstudy.fufu.demo.data.overlay.HudFormatter.buildHudLines(newLogs, maxLines = 4)
                if (hudLines.isNotEmpty()) {
                    val stage = com.yourstudy.fufu.demo.data.overlay.HudFormatter.resolveCurrentStage(newLogs)
                    val lastLvl = hudLines.last().level
                    val dotColor = when {
                        stage == "已完成" -> 0xFF4ADE80.toInt()
                        stage == "执行异常" || lastLvl == "ERR" -> 0xFFF87171.toInt()
                        stage == "已停止" || lastLvl == "WRN" -> 0xFFFBBF24.toInt()
                        else -> 0xFF4ADE80.toInt()
                    }
                    FloatingWindowService.updateHud(stage, dotColor, hudLines)
                }
            }
        }
        return engine
    }

    fun runTestScript(resetStall: Boolean = true) {
        // 先检查投屏授权（授权随进程重启失效，未授权时明确报错而不是跑一半炸掉）
        if (!captureHelper.isBound) {
            MediaProjectionService.start(getApplication())
            _uiState.update {
                it.copy(error = "需要截屏授权：请在主界面点『运行脚本』，在系统弹窗点『立即开始』，授权后会自动续跑")
            }
            return
        }
        // 先取消旧任务并等它真正退出，避免双引擎同时操作屏幕（B0）
        val previous = runJob
        runJob = viewModelScope.launch {
            previous?.cancel()
            previous?.join()
            _rawLogs.value = emptyList()
            _uiState.update { it.copy(error = null) }
            val engine = createScriptEngine()
            currentEngine = engine
            // B2：刷盘未落盘的去抖草稿并直读 DataStore 快照，消灭冷启 StateFlow 默认值竞态
            val pendingDraft = draftConfig.value
            if (pendingDraft != null) {
                saveDebounceJob?.cancel()
                configRepo.save(pendingDraft)
                draftConfig.value = null
            }
            val cfg = configRepo.flow.first()
            startWatchdog(engine, resetStall)
            try {
                engine.run(script = SampleScripts.muffinDailyV3(cfg))
            } finally {
                if (currentEngine === engine) currentEngine = null
            }
        }
    }

    // ===== D5：看门狗（卡死检测 + 自动重跑） =====
    private var watchdogJob: Job? = null
    private var stallRestartCount = 0

    private fun appendLocal(type: String, msg: String) {
        if (type == "DEBUG" && !config.value.enableDetailedLog) return
        _rawLogs.value = _rawLogs.value + ScriptEngine.LogEntry(type = type, message = msg)
    }

    private fun startWatchdog(engine: ScriptEngine, resetStall: Boolean) {
        if (resetStall) stallRestartCount = 0
        watchdogJob?.cancel()
        watchdogJob = viewModelScope.launch {
            while (isActive) {
                delay(30_000)
                if (engine.state.value != ScriptEngine.State.RUNNING) continue
                // B3 诚实看门狗：比对引擎真实进度心跳时间（轮询/DEBUG 日志不再续命）
                val silentMs = System.currentTimeMillis() - engine.lastProgressAt.value
                if (silentMs > 7 * 60_000) {
                    if (stallRestartCount >= 2) {
                        appendLocal("ERROR", "看门狗：静默 ${silentMs / 1000}s，已达重跑上限(2) → 放弃")
                        engine.stop()
                        break
                    }
                    stallRestartCount++
                    appendLocal("ERROR", "看门狗：静默 ${silentMs / 1000}s 判定卡死 → 停止并自动重跑（第 $stallRestartCount/2 次）")
                    // 经 runTestScript 的 cancel+join 接管旧任务（B0），不再固定延时赌旧引擎已停
                    runTestScript(resetStall = false)
                    break
                }
            }
        }
    }

    fun pauseScript() = currentEngine?.pause()
    fun resumeScript() = currentEngine?.resume()
    fun stopScript() {
        val engine = currentEngine
        val st = engine?.state?.value
        if (st == ScriptEngine.State.RUNNING || st == ScriptEngine.State.PAUSED) {
            engine.stop()
        } else if (runJob?.isActive == true) {
            runJob?.cancel()
        }
    }
    fun clearLogs() {
        _rawLogs.value = emptyList()
        currentEngine?.clearLogs()
    }

    fun prepareCapture(): Intent {
        MediaProjectionService.start(getApplication())
        return captureHelper.createIntent()
    }

    fun updateInputServiceState(ready: Boolean) {
        _uiState.update { it.copy(inputServiceReady = ready) }
    }

    /** 刷新环境就绪状态（投屏 + 无障碍），供 UI 状态灯与运行前检查使用 */
    fun updateEnvState() {
        _uiState.update {
            it.copy(
                inputServiceReady = AutoInputService.isReady(),
                projectionReady = captureHelper.isBound
            )
        }
    }

    fun isProjectionBound(): Boolean = captureHelper.isBound

    fun onPermissionResult(resultCode: Int, data: Intent?) {
        viewModelScope.launch {
            // 脚本运行中禁止测试路径抢截屏（会覆写 bind 且曾直连点击，B0）
            if (currentEngine?.state?.value == ScriptEngine.State.RUNNING) {
                appendLocal("WARN", "脚本运行中，忽略截屏测试授权结果")
                return@launch
            }
            try {
                _uiState.update { it.copy(loading = true, error = null) }
                captureHelper.bind(resultCode, data)
                _uiState.update { it.copy(projectionReady = true) }

                val bitmap = withContext(Dispatchers.IO) {
                    captureHelper.capture()
                }

                if (bitmap == null) {
                    _uiState.update { it.copy(loading = false, error = "截图失败") }
                    return@launch
                }

                _uiState.update { it.copy(bitmap = bitmap) }

                val ocrText = if (_uiState.value.ocrReady) {
                    ocrEngine.recognize(bitmap)
                } else "[OCR 未就绪]"

                val findResult = findRedPointAndTap(bitmap)

                _uiState.update {
                    it.copy(ocrText = ocrText, findResult = findResult, loading = false)
                }

                if (pendingContinueAfterAuth) {
                    pendingContinueAfterAuth = false
                    requestRun("投屏授权续跑")
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(loading = false, error = e.message ?: "未知错误") }
            }
        }
    }

    private suspend fun findRedPointAndTap(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        try {
            val redPoints = dataImageFinder.findColor(bitmap, Color.RED, tolerance = 50)
            if (redPoints.isNotEmpty()) {
                // B0：测试路径不再直连点击（曾绕过引擎在脚本运行期误点）；仅报告检出结果
                return@withContext "✅ 找到 ${redPoints.size} 个红点（测试路径不直连点击）"
            }
            "❌ 没找到红点"
        } catch (e: Exception) {
            "❌ 找色失败: ${e.message}"
        }
    }

    override fun onCleared() {
        logCollectJob?.cancel()
        FloatingWindowService.clearCallbacks()
        FloatingWindowService.stop(getApplication())
        captureHelper.release()
        ocrEngine.release()
        MediaProjectionService.stop(getApplication())
        super.onCleared()
    }

    companion object {
        /** 根据 enableDetailedLog 过滤 DEBUG 条目（供 UI 展示与日志保留复用） */
        fun filterLogs(
            entries: List<ScriptEngine.LogEntry>,
            enableDetailedLog: Boolean
        ): List<ScriptEngine.LogEntry> =
            if (enableDetailedLog) entries else entries.filter { it.type != "DEBUG" }
    }
}
