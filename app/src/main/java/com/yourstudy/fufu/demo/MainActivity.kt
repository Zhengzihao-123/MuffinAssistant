package com.yourstudy.fufu.demo

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.ui.platform.ComposeView
import com.yourstudy.fufu.demo.ui.SplashView
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.overlay.FloatingWindowService
import com.yourstudy.fufu.demo.ui.MainViewModel
import com.yourstudy.fufu.demo.ui.UpdateUiState

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val pendingAutoRun = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            consumeAutoRunExtra(intent)
        }
        val contentHost = FrameLayout(this)
        val composeView = ComposeView(this).apply {
            setContent {
                MaterialTheme {
                    CaptureScreen(
                        viewModel = viewModel,
                        pendingAutoRun = pendingAutoRun.value,
                        onAutoRunConsumed = { pendingAutoRun.value = false }
                    )
                }
            }
        }
        contentHost.addView(
            composeView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(contentHost)

        if (savedInstanceState == null) {
            lateinit var splashView: SplashView
            splashView = SplashView(this) {
                contentHost.removeView(splashView)
            }
            splashView.setTargetView(composeView)
            contentHost.addView(
                splashView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            splashView.start()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeAutoRunExtra(intent)
    }

    private fun consumeAutoRunExtra(intent: Intent?) {
        if (intent?.getBooleanExtra("auto_run", false) == true) {
            intent.removeExtra("auto_run")
            pendingAutoRun.value = true
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.updateEnvState()
    }
}

private enum class ConfigTab(val label: String) {
    WORK("打工"),
    BATTLE("战斗"),
    GUILD("旅团"),
    DAILY("日常"),
    OTHER("其他"),
    LOG("日志")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureScreen(
    viewModel: MainViewModel,
    pendingAutoRun: Boolean,
    onAutoRunConsumed: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val runAction by viewModel.runAction.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val updateAction by viewModel.updateAction.collectAsStateWithLifecycle()
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(ConfigTab.WORK.ordinal) }
    var pendingOverlayThenRun by rememberSaveable { mutableStateOf(false) }
    val selectedTab = ConfigTab.entries.getOrElse(selectedTabIndex) { ConfigTab.WORK }

    // B2：冷启/热启的 auto_run 标记由 Compose 一次性消费后清除，统一走 requestRun
    LaunchedEffect(pendingAutoRun) {
        if (pendingAutoRun) {
            onAutoRunConsumed()
            selectedTabIndex = ConfigTab.LOG.ordinal
            if (FloatingWindowService.hasOverlayPermission(context)) {
                FloatingWindowService.start(context)
            }
            viewModel.requestRun("定时自动跑")
        }
    }

    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            viewModel.onPermissionResult(result.resultCode, result.data)
        } else {
            viewModel.onProjectionPermissionDenied()
        }
        viewModel.updateEnvState()
    }

    // B2：ViewModel 自愈链发出的弹窗指令（Activity 只留权限弹窗接线）
    LaunchedEffect(runAction) {
        when (runAction) {
            MainViewModel.RunAction.RequestProjection -> {
                viewModel.consumeRunAction()
                projectionLauncher.launch(viewModel.prepareCapture())
            }
            MainViewModel.RunAction.RequestAccessibility -> {
                viewModel.consumeRunAction()
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            null -> Unit
        }
    }

    // 应用内更新：安装未知来源授权与 APK 安装器拉起
    LaunchedEffect(updateAction) {
        when (val action = updateAction) {
            is MainViewModel.UpdateAction.RequestInstallUnknownApps -> {
                viewModel.consumeUpdateAction()
                runCatching { context.startActivity(action.intent) }
            }
            is MainViewModel.UpdateAction.LaunchApkInstaller -> {
                viewModel.consumeUpdateAction()
                runCatching { context.startActivity(action.intent) }
            }
            null -> Unit
        }
    }

    // 从系统设置页返回时：处理悬浮窗授权后自动启动、无障碍授权自动续跑、未知来源安装权限续装
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (pendingOverlayThenRun) {
                    pendingOverlayThenRun = false
                    if (FloatingWindowService.hasOverlayPermission(context)) {
                        FloatingWindowService.start(context)
                        viewModel.requestRun("悬浮窗授权续跑")
                    }
                }
                viewModel.onAccessibilityReturned()
                viewModel.onInstallPermissionReturned()
                viewModel.refreshUpdateMetadata()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("麦芬小助手") },
                actions = {
                    // 环境状态灯置于顶栏右侧，节省纵向空间并始终可见
                    Row(
                        modifier = Modifier.padding(end = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (state.projectionReady) "投屏 ✓" else "投屏 ✗",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (!state.projectionReady) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            if (state.inputServiceReady) "无障碍 ✓" else "无障碍 ✗",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (!state.inputServiceReady) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        bottomBar = {
            // 底部固定单按钮：点击运行脚本时同时自动开启悬浮窗（暂停/停止/退出统一在悬浮窗操作）
            Surface(
                tonalElevation = 2.dp,
                shadowElevation = 4.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Button(
                        onClick = {
                            selectedTabIndex = ConfigTab.LOG.ordinal
                            if (FloatingWindowService.hasOverlayPermission(context)) {
                                FloatingWindowService.start(context)
                                viewModel.requestRun("手动点击")
                            } else {
                                pendingOverlayThenRun = true
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(if (state.loading) "处理中..." else "▶ 运行脚本", maxLines = 1)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // 顶部页签栏：点击直接切换页面（替代原折叠下拉列表）
            PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
                ConfigTab.entries.forEach { tab ->
                    Tab(
                        selected = tab == selectedTab,
                        onClick = { selectedTabIndex = tab.ordinal },
                        text = {
                            Text(
                                text = tab.label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                        }
                    )
                }
            }

            Crossfade(
                targetState = selectedTab,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                label = "config_tab_page"
            ) { tab ->
                if (tab == ConfigTab.LOG) {
                    LogTabPage(logs = logs)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (tab) {
                            ConfigTab.WORK -> WorkGroupCard(cfg = cfg, onUpdate = viewModel::saveConfig)
                            ConfigTab.BATTLE -> BattleGroupCard(cfg = cfg, onUpdate = viewModel::saveConfig)
                            ConfigTab.GUILD -> GuildGroupCard(cfg = cfg, onUpdate = viewModel::saveConfig)
                            ConfigTab.DAILY -> DailyGroupCard(cfg = cfg, onUpdate = viewModel::saveConfig)
                            ConfigTab.OTHER -> {
                                OtherGroupCard(cfg = cfg, onUpdate = viewModel::saveConfig)
                                UpdateAndHotfixCard(
                                    cfg = cfg,
                                    updateState = updateState,
                                    onUpdateConfig = viewModel::saveConfig,
                                    onCheckUpdates = { viewModel.checkForUpdates(silent = false) },
                                    onDownloadInstallApk = viewModel::downloadAndInstallUpdate,
                                    onApplyHotfix = viewModel::applyHotfix,
                                    onClearHotfix = viewModel::clearHotfix
                                )
                            }
                            ConfigTab.LOG -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogTabPage(logs: List<com.yourstudy.fufu.demo.script.ScriptEngine.LogEntry>) {
    val logScroll = rememberScrollState()
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            logScroll.animateScrollTo(logScroll.maxValue)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "执行日志",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                "最近 ${logs.takeLast(200).size} 行",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(8.dp)),
            color = Color(0xFF1E1E1E)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(logScroll)
                    .padding(10.dp)
            ) {
                if (logs.isEmpty()) {
                    Text(
                        "（点击底部「运行脚本」开始）\n" +
                            "缺授权会自动引导；报错会如实显示在这里。",
                        color = Color(0xFF888888),
                        fontSize = 13.sp
                    )
                } else {
                    // 纯 ASCII 前缀 + 只渲染最近 200 行：emoji 前缀曾触发 Compose
                    // 固有宽度测量在框架 Layout 的 span 转换崩溃
                    Text(
                        text = logs.takeLast(200).joinToString("\n") { log ->
                            val prefix = when (log.type) {
                                "OK" -> "[OK] "
                                "WARN" -> "[WARN] "
                                "ERROR" -> "[ERR] "
                                "INFO" -> "[INFO] "
                                else -> "[DBG] "
                            }
                            "$prefix ${log.message}"
                        },
                        modifier = Modifier.fillMaxWidth(),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = Color(0xFFE0E0E0)
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkGroupCard(cfg: MuffinConfig, onUpdate: (MuffinConfig) -> Unit) {
    var intervalInput by remember(cfg.shoutIntervalSec) {
        mutableStateOf(cfg.shoutIntervalSec.toString())
    }
    val baseSummary = "托管${if (cfg.autoHosting) "开" else "关"} · 邀固定复开 · 自动同意${if (cfg.autoAcceptInvite) "开" else "关"}"
    val worldPreview = listOf(cfg.shoutPrefix.trim(), "${cfg.shoutJob}${cfg.shoutRole}", cfg.shoutText.trim())
        .filter { it.isNotEmpty() }
        .joinToString(" ")
    val enterModeLabel = MuffinConfig.ENTER_SHOUT_MODES.getOrElse(cfg.enterShoutMode) { "第1条" }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupedConfigCard(title = "挂机与邀请", summary = baseSummary) {
            ConfigSwitchRow(
                label = "系统托管（日常完成后开启）",
                subtitle = "启动时先退出托管防拉队打乱日常，收尾再按此开关开启",
                checked = cfg.autoHosting,
                onCheckedChange = { onUpdate(cfg.copy(autoHosting = it)) }
            )
            ConfigSwitchRow(
                label = "收尾重开接受邀请（固定开启）",
                subtitle = "开局防打扰会关接受邀请，每次任务最后固定重新开启",
                checked = true,
                onCheckedChange = { onUpdate(cfg.copy(restoreAcceptInvite = true)) }
            )
            ConfigSwitchRow(
                label = "自动同意组队邀请",
                subtitle = "检测到「组队邀请」弹窗自动点击「同意」",
                checked = cfg.autoAcceptInvite,
                onCheckedChange = { onUpdate(cfg.copy(autoAcceptInvite = it)) }
            )
            ConfigSwitchRow(
                label = "战斗结束回主页喊话打工",
                subtitle = "回到主城后自动发送下方「世界喊话」招人",
                checked = cfg.doEndBattleShout,
                onCheckedChange = { onUpdate(cfg.copy(doEndBattleShout = it)) }
            )
            ConfigSwitchRow(
                label = "日常完成后继续打工",
                subtitle = "日常跑完后自动进入持续打工监听循环",
                checked = cfg.continueWorkAfterDaily,
                onCheckedChange = { onUpdate(cfg.copy(continueWorkAfterDaily = it)) }
            )
        }

        GroupedConfigCard(
            title = "世界喊话",
            summary = if (cfg.doShout) "开 · ${cfg.shoutRepeatCount}次 / ${cfg.shoutIntervalSec}s · ${cfg.shoutJob}${cfg.shoutRole}" else "关"
        ) {
            ConfigSwitchRow(
                label = "收尾世界喊话",
                checked = cfg.doShout,
                onCheckedChange = { onUpdate(cfg.copy(doShout = it)) }
            )
            ConfigStepperRow(
                label = "喊话重复次数",
                value = cfg.shoutRepeatCount,
                min = MuffinConfig.MIN_SHOUT_REPEAT,
                max = MuffinConfig.MAX_SHOUT_REPEAT,
                onValueChange = { onUpdate(cfg.copy(shoutRepeatCount = it)) }
            )
            OutlinedTextField(
                value = intervalInput,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(5)
                    intervalInput = digits
                    digits.toIntOrNull()?.let { parsed ->
                        onUpdate(
                            cfg.copy(
                                shoutIntervalSec = parsed.coerceIn(
                                    MuffinConfig.MIN_SHOUT_INTERVAL_SEC,
                                    MuffinConfig.MAX_SHOUT_INTERVAL_SEC
                                )
                            )
                        )
                    }
                },
                label = { Text("喊话间隔（秒，重复 > 1 时生效，建议 ≥ 1800）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = cfg.shoutPrefix,
                onValueChange = { onUpdate(cfg.copy(shoutPrefix = it.take(MuffinConfig.MAX_WORK_SHOUT_LEN))) },
                label = { Text("世界喊话内容（0~25字 + 职业 + 职能）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactDropdownButton(
                    label = "职业",
                    selected = cfg.shoutJob,
                    options = MuffinConfig.SHOUT_JOBS,
                    modifier = Modifier.weight(1f),
                    onSelect = { onUpdate(cfg.copy(shoutJob = it)) }
                )
                CompactDropdownButton(
                    label = "职能",
                    selected = cfg.shoutRole,
                    options = MuffinConfig.SHOUT_ROLES,
                    modifier = Modifier.weight(1f),
                    onSelect = { onUpdate(cfg.copy(shoutRole = it)) }
                )
            }
            Text(
                text = "组合预览：$worldPreview",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = cfg.shoutText,
                onValueChange = { onUpdate(cfg.copy(shoutText = it)) },
                label = { Text("喊话补充正文 / 尾巴（可选）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        GroupedConfigCard(
            title = "进本喊话（25字内）",
            summary = if (cfg.doEnterDungeonShout) "开 · $enterModeLabel" else "关"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("进本喊话", style = MaterialTheme.typography.bodySmall)
                CompactDropdownButton(
                    label = null,
                    selected = enterModeLabel,
                    options = MuffinConfig.ENTER_SHOUT_MODES,
                    modifier = Modifier.weight(1f),
                    onSelect = { chosen ->
                        val idx = MuffinConfig.ENTER_SHOUT_MODES.indexOf(chosen).coerceAtLeast(0)
                        onUpdate(cfg.copy(enterShoutMode = idx))
                    }
                )
                Switch(
                    checked = cfg.doEnterDungeonShout,
                    onCheckedChange = { onUpdate(cfg.copy(doEnterDungeonShout = it)) }
                )
            }
            Text(
                "进本喊话内容（25字内）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LabeledSingleLineInput("第1条", cfg.enterShoutLine1) {
                onUpdate(cfg.copy(enterShoutLine1 = it.take(MuffinConfig.MAX_WORK_SHOUT_LEN)))
            }
            LabeledSingleLineInput("第2条", cfg.enterShoutLine2) {
                onUpdate(cfg.copy(enterShoutLine2 = it.take(MuffinConfig.MAX_WORK_SHOUT_LEN)))
            }
            LabeledSingleLineInput("第3条", cfg.enterShoutLine3) {
                onUpdate(cfg.copy(enterShoutLine3 = it.take(MuffinConfig.MAX_WORK_SHOUT_LEN)))
            }
            LabeledSingleLineInput("第4条", cfg.enterShoutLine4) {
                onUpdate(cfg.copy(enterShoutLine4 = it.take(MuffinConfig.MAX_WORK_SHOUT_LEN)))
            }
        }

        TimeoutStrategyCard(cfg = cfg, onUpdate = onUpdate)
    }
}

@Composable
private fun TimeoutStrategyCard(cfg: MuffinConfig, onUpdate: (MuffinConfig) -> Unit) {
    var prepInput by remember(cfg.prepTimeoutSec) { mutableStateOf(cfg.prepTimeoutSec.toString()) }
    var battleInput by remember(cfg.battleTimeoutSec) { mutableStateOf(cfg.battleTimeoutSec.toString()) }
    val summary = buildString {
        append("准备")
        append(if (cfg.enablePrepTimeout) "${cfg.prepTimeoutSec}s" else "关")
        append(" · 战斗")
        append(if (cfg.enableBattleTimeout) "${cfg.battleTimeoutSec}s" else "关")
    }

    GroupedConfigCard(title = "超时与退队策略", summary = summary) {
        ConfigSwitchRow(
            label = "准备阶段超时退队",
            subtitle = "房间等待或「战斗耗时 00:00」未开战时按系统时钟计时",
            checked = cfg.enablePrepTimeout,
            onCheckedChange = { onUpdate(cfg.copy(enablePrepTimeout = it)) }
        )
        OutlinedTextField(
            value = prepInput,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(4)
                prepInput = digits
                val parsed = digits.toIntOrNull()
                if (parsed != null && parsed in MuffinConfig.MIN_TIMEOUT_SEC..MuffinConfig.MAX_TIMEOUT_SEC) {
                    onUpdate(cfg.copy(prepTimeoutSec = parsed))
                }
            },
            label = { Text("准备阶段超时（秒，${MuffinConfig.MIN_TIMEOUT_SEC}~${MuffinConfig.MAX_TIMEOUT_SEC}，默认 120）") },
            enabled = cfg.enablePrepTimeout,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
        ConfigSwitchRow(
            label = "战斗阶段超时退队",
            subtitle = "优先读取左侧「战斗耗时」面板；连续识别失败自动回退系统时钟",
            checked = cfg.enableBattleTimeout,
            onCheckedChange = { onUpdate(cfg.copy(enableBattleTimeout = it)) }
        )
        OutlinedTextField(
            value = battleInput,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(4)
                battleInput = digits
                val parsed = digits.toIntOrNull()
                if (parsed != null && parsed in MuffinConfig.MIN_TIMEOUT_SEC..MuffinConfig.MAX_TIMEOUT_SEC) {
                    onUpdate(cfg.copy(battleTimeoutSec = parsed))
                }
            },
            label = { Text("战斗阶段超时（秒，${MuffinConfig.MIN_TIMEOUT_SEC}~${MuffinConfig.MAX_TIMEOUT_SEC}，默认 120）") },
            enabled = cfg.enableBattleTimeout,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "说明：默认关闭；开启后默认 120 秒（2 分钟）。立即退队、死亡退队等暂留待后续版本。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CompactDropdownButton(
    label: String?,
    selected: String,
    options: List<String>,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (label != null) "$label：$selected ▾" else "$selected ▾",
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}

@Composable
private fun LabeledSingleLineInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun BattleGroupCard(cfg: MuffinConfig, onUpdate: (MuffinConfig) -> Unit) {
    val dragonSummary = if (!cfg.doElong) {
        "关"
    } else if (cfg.doElongMatch) {
        "${cfg.elongCount}+匹1"
    } else {
        "${cfg.elongCount}"
    }
    val dungeonSummary = if (cfg.doMijing) "${cfg.mijingCount}" else "关"
    val staminaSummary = if (cfg.doMijingStaminaBuy) "${cfg.mijingStaminaBuyCount}" else "关"
    val summary = "恶龙$dragonSummary · 秘境$dungeonSummary · 体力$staminaSummary"

    GroupedConfigCard(title = "战斗组", summary = summary) {
        ConfigSwitchRow(
            label = "开启恶龙",
            checked = cfg.doElong,
            onCheckedChange = { onUpdate(cfg.copy(doElong = it)) }
        )
        ConfigStepperRow(
            label = "恶龙场次",
            value = cfg.elongCount,
            min = 0,
            max = 3,
            onValueChange = { onUpdate(cfg.copy(elongCount = it)) }
        )
        ConfigSwitchRow(
            label = "恶龙匹配",
            subtitle = "开启后先额外匹配完成1场，再退队走邀请+佣兵流程",
            checked = cfg.doElongMatch,
            onCheckedChange = { onUpdate(cfg.copy(doElongMatch = it)) }
        )
        HorizontalDivider()
        ConfigSwitchRow(
            label = "开启秘境",
            checked = cfg.doMijing,
            onCheckedChange = { onUpdate(cfg.copy(doMijing = it)) }
        )
        ConfigStepperRow(
            label = "秘境场次",
            value = cfg.mijingCount,
            min = 0,
            max = 3,
            onValueChange = { onUpdate(cfg.copy(mijingCount = it)) }
        )
        ConfigSwitchRow(
            label = "开启体力购买",
            checked = cfg.doMijingStaminaBuy,
            onCheckedChange = { onUpdate(cfg.copy(doMijingStaminaBuy = it)) }
        )
        ConfigStepperRow(
            label = "秘境买体力次数",
            value = cfg.mijingStaminaBuyCount,
            min = 0,
            max = 3,
            onValueChange = { onUpdate(cfg.copy(mijingStaminaBuyCount = it)) }
        )
    }
}

@Composable
private fun GuildGroupCard(cfg: MuffinConfig, onUpdate: (MuffinConfig) -> Unit) {
    var ballMaxInput by remember(cfg.hamsterBallMaxDiamonds) {
        mutableStateOf(cfg.hamsterBallMaxDiamonds.toString())
    }
    val mark = { b: Boolean -> if (b) "✓" else "✗" }
    val summary = "浇水${mark(cfg.doGuildWatering)} · 服务区${mark(cfg.doGuildServiceBuy)} · 任务${mark(cfg.doGuildQuests)} · 球${mark(cfg.doGuildHamsterBall)}(≤${cfg.hamsterBallMaxDiamonds}钻) · 愿${mark(cfg.doGuildWishWall)}"

    GroupedConfigCard(title = "旅团组", summary = summary) {
        ConfigSwitchRow(
            label = "旅团浇水（大厅旅团之树）",
            checked = cfg.doGuildWatering,
            onCheckedChange = { onUpdate(cfg.copy(doGuildWatering = it)) }
        )
        ConfigStepperRow(
            label = "浇水付费次数（0=只免费）",
            value = cfg.guildWaterPaidCount,
            min = 0,
            max = 4,
            onValueChange = { onUpdate(cfg.copy(guildWaterPaidCount = it)) }
        )
        ConfigSwitchRow(
            label = "旅团服务区快速购买（按上次自选清单）",
            subtitle = "消耗旅团树叶一键购买推荐商品",
            checked = cfg.doGuildServiceBuy,
            onCheckedChange = { onUpdate(cfg.copy(doGuildServiceBuy = it)) }
        )
        ConfigSwitchRow(
            label = "旅团任务与成就领取",
            checked = cfg.doGuildQuests,
            onCheckedChange = { onUpdate(cfg.copy(doGuildQuests = it)) }
        )
        ConfigSwitchRow(
            label = "仓鼠球计划推球与礼包检查",
            subtitle = "推球免费；顶部礼包仅在现价 ≤ 星钻阈值时购买",
            checked = cfg.doGuildHamsterBall,
            onCheckedChange = { onUpdate(cfg.copy(doGuildHamsterBall = it)) }
        )
        OutlinedTextField(
            value = ballMaxInput,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(4)
                ballMaxInput = digits
                digits.toIntOrNull()?.let { parsed ->
                    onUpdate(cfg.copy(hamsterBallMaxDiamonds = parsed.coerceIn(0, 2000)))
                }
            },
            label = { Text("仓鼠球阶段礼包星钻上限（默认 0=仅买免费）") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        ConfigSwitchRow(
            label = "旅团许愿墙领取与自动重选",
            subtitle = "满愿领取后自动按记忆/设定道具重新许愿",
            checked = cfg.doGuildWishWall,
            onCheckedChange = { onUpdate(cfg.copy(doGuildWishWall = it)) }
        )
        OutlinedTextField(
            value = cfg.guildWishItemName,
            onValueChange = { onUpdate(cfg.copy(guildWishItemName = it)) },
            label = { Text("许愿道具名称（可选，留空自动沿用上次所选）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        ConfigSwitchRow(
            label = "旅团调查队自动清空秘钥（默认开）",
            subtitle = "秘钥 > 0 时开启调查并拉在线镜像连刷",
            checked = cfg.doGuildInvestigation,
            onCheckedChange = { onUpdate(cfg.copy(doGuildInvestigation = it)) }
        )
    }
}

@Composable
private fun DailyGroupCard(cfg: MuffinConfig, onUpdate: (MuffinConfig) -> Unit) {
    val mark = { b: Boolean -> if (b) "✓" else "✗" }
    val summary = "资源${mark(cfg.doResource)} · 强化${mark(cfg.doEquip)} · 放技${mark(cfg.doActiveSkillCast)} · 手册${mark(cfg.doHandbookClaim)} · 定时${mark(cfg.autoDaily)}"

    GroupedConfigCard(title = "日常组", summary = summary) {
        ConfigSwitchRow(
            label = "资源日常（麦芬助手+兑换卢恩）",
            checked = cfg.doResource,
            onCheckedChange = { onUpdate(cfg.copy(doResource = it)) }
        )
        ConfigSwitchRow(
            label = "猫猫烤箱（每日烘焙1次猫包）",
            subtitle = "耗果木升温出炉，不耗星钻",
            checked = cfg.doCatOven,
            onCheckedChange = { onUpdate(cfg.copy(doCatOven = it)) }
        )
        ConfigSwitchRow(
            label = "仓鼠百货快速购买（按上次自选清单）",
            subtitle = "不限金额直接一键购买自选商品",
            checked = cfg.doHamsterShop,
            onCheckedChange = { onUpdate(cfg.copy(doHamsterShop = it)) }
        )
        ConfigSwitchRow(
            label = "装备强化（最左武器部位强化1次）",
            checked = cfg.doEquip,
            onCheckedChange = { onUpdate(cfg.copy(doEquip = it)) }
        )
        ConfigSwitchRow(
            label = "装备洗炼（最左武器洗炼1次并保留原有）",
            subtitle = "不替换原属性词条",
            checked = cfg.doEquipRefine,
            onCheckedChange = { onUpdate(cfg.copy(doEquipRefine = it)) }
        )
        ConfigSwitchRow(
            label = "装备熔炼（低阶套装转化）",
            subtitle = "按游戏内默认勾选品质点击转化",
            checked = cfg.doEquipMelt,
            onCheckedChange = { onUpdate(cfg.copy(doEquipMelt = it)) }
        )
        ConfigSwitchRow(
            label = "月签到（营地旅行活动）",
            checked = cfg.doMonthSignin,
            onCheckedChange = { onUpdate(cfg.copy(doMonthSignin = it)) }
        )
        ConfigSwitchRow(
            label = "签到里程碑领取（有红点时）",
            checked = cfg.claimMonthSigninMilestone,
            onCheckedChange = { onUpdate(cfg.copy(claimMonthSigninMilestone = it)) }
        )
        ConfigSwitchRow(
            label = "冒险手册每日领取",
            checked = cfg.doHandbookClaim,
            onCheckedChange = { onUpdate(cfg.copy(doHandbookClaim = it)) }
        )
        ConfigSwitchRow(
            label = "冒险手册每周领取",
            checked = cfg.doHandbookWeekly,
            onCheckedChange = { onUpdate(cfg.copy(doHandbookWeekly = it)) }
        )
        ConfigSwitchRow(
            label = "宝藏湖收物与充磁",
            checked = cfg.doTreasureLake,
            onCheckedChange = { onUpdate(cfg.copy(doTreasureLake = it)) }
        )
        ConfigSwitchRow(
            label = "纸翼大作战积分领取",
            checked = cfg.doPaperPlane,
            onCheckedChange = { onUpdate(cfg.copy(doPaperPlane = it)) }
        )
        ConfigSwitchRow(
            label = "拾光奇旅（营地限时·免费轨）",
            subtitle = "营地识别到入口才进入，领右上经验红点与左侧一键领取，绝不点激活",
            checked = cfg.doShiGuangQiLv,
            onCheckedChange = { onUpdate(cfg.copy(doShiGuangQiLv = it)) }
        )
        ConfigSwitchRow(
            label = "战队经理（麦乐兽限时活动）",
            subtitle = "自动匹配至每日 5 档全绿勾，命中结算提前返回，最后领上方总分奖励",
            checked = cfg.doTeamManager,
            onCheckedChange = { onUpdate(cfg.copy(doTeamManager = it)) }
        )
        ConfigSwitchRow(
            label = "月月卡每日领取（未激活跳过）",
            checked = cfg.doMonthCard,
            onCheckedChange = { onUpdate(cfg.copy(doMonthCard = it)) }
        )
        ConfigSwitchRow(
            label = "活动免费礼包（免费星钻）",
            checked = cfg.doFreeGift,
            onCheckedChange = { onUpdate(cfg.copy(doFreeGift = it)) }
        )
        ConfigSwitchRow(
            label = "星辰同行免费轨领取",
            checked = cfg.doStarCompanion,
            onCheckedChange = { onUpdate(cfg.copy(doStarCompanion = it)) }
        )
        ConfigSwitchRow(
            label = "麦乐兽强化（最左宠升1级×2）",
            subtitle = "耗金币与材料，固定点按不匹配图片",
            checked = cfg.doPetEnhance,
            onCheckedChange = { onUpdate(cfg.copy(doPetEnhance = it)) }
        )
        ConfigSwitchRow(
            label = "主动释放技能（完成每日战术技能任务）",
            subtitle = "右下齿轮切手动 → 等20s → 连点右技能10s → 恢复自动",
            checked = cfg.doActiveSkillCast,
            onCheckedChange = { onUpdate(cfg.copy(doActiveSkillCast = it)) }
        )
        ConfigSwitchRow(
            label = "升级技能·重置左上技能",
            subtitle = "固定点击重置后回升（跨职业通用）",
            checked = cfg.doSkillResetUpgrade,
            onCheckedChange = { onUpdate(cfg.copy(doSkillResetUpgrade = it)) }
        )
        ConfigSwitchRow(
            label = "星途强化（稚星道途）",
            subtitle = "从左到右、从上到下依次最大升级 6 个星位直至按钮变灰，耗金币与星材",
            checked = cfg.doStarPathUpgrade,
            onCheckedChange = { onUpdate(cfg.copy(doStarPathUpgrade = it)) }
        )
        HorizontalDivider()
        ConfigSwitchRow(
            label = "每天 05:30 自动跑",
            subtitle = "需模拟器常开；日常 5 点刷新后",
            checked = cfg.autoDaily,
            onCheckedChange = { onUpdate(cfg.copy(autoDaily = it)) }
        )
    }
}

@Composable
private fun OtherGroupCard(cfg: MuffinConfig, onUpdate: (MuffinConfig) -> Unit) {
    val summary = "详细日志${if (cfg.enableDetailedLog) "开" else "关"}"

    GroupedConfigCard(title = "其他组", summary = summary) {
        ConfigSwitchRow(
            label = "启用详细日志（DEBUG）",
            subtitle = "关闭后不保留调试细节，仅显示主流程日志",
            checked = cfg.enableDetailedLog,
            onCheckedChange = { onUpdate(cfg.copy(enableDetailedLog = it)) }
        )
    }
}

@Composable
private fun UpdateAndHotfixCard(
    cfg: MuffinConfig,
    updateState: UpdateUiState,
    onUpdateConfig: (MuffinConfig) -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadInstallApk: () -> Unit,
    onApplyHotfix: () -> Unit,
    onClearHotfix: () -> Unit
) {
    val context = LocalContext.current
    val patchLabel = updateState.activeHotfix?.let { "补丁 #${it.patchVersion}" } ?: "内置资源"
    val summary = "v${updateState.installedVersionName} · $patchLabel"
    val openBrowser = { url: String ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    GroupedConfigCard(title = "更新与热更（GitHub）", summary = summary) {
        Text(
            "应用版本：v${updateState.installedVersionName}（build ${updateState.installedVersionCode}）",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            if (updateState.activeHotfix != null) {
                "资源补丁：#${updateState.activeHotfix.patchVersion}（基于 build ${updateState.activeHotfix.baseVersionCode}）"
            } else {
                "资源补丁：未安装（使用 APK 内置模板与识别配置）"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
        ConfigSwitchRow(
            label = "启动时自动检查更新",
            subtitle = "仅向 GitHub 请求版本与补丁清单，不上传任何个人或游戏信息",
            checked = cfg.autoCheckUpdate,
            onCheckedChange = { onUpdateConfig(cfg.copy(autoCheckUpdate = it)) }
        )
        OutlinedTextField(
            value = cfg.githubMirrorPrefix,
            onValueChange = { onUpdateConfig(cfg.copy(githubMirrorPrefix = it)) },
            label = { Text("GitHub 下载加速前缀（选填）") },
            placeholder = { Text("留空直连，仅支持 https://") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "应用更新：${updateState.apkStatusText}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "资源补丁：${updateState.hotfixStatusText}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        updateState.errorMessage?.let { err ->
            Text(
                err,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (updateState.checking) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (updateState.downloadingApk) {
            LinearProgressIndicator(
                progress = { updateState.apkProgress / 100f },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "正在下载安装包：${updateState.apkProgress}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (updateState.applyingHotfix) {
            LinearProgressIndicator(
                progress = { updateState.hotfixProgress / 100f },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "正在下载资源补丁：${updateState.hotfixProgress}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onCheckUpdates,
                enabled = !updateState.checking && !updateState.downloadingApk && !updateState.applyingHotfix,
                modifier = Modifier.weight(1f)
            ) {
                Text(if (updateState.checking) "检查中..." else "检查更新", maxLines = 1)
            }
            TextButton(onClick = { openBrowser(updateState.releasePageUrl) }) {
                Text("发布页", maxLines = 1)
            }
        }
        updateState.availableRelease?.let { release ->
            if (release.body.isNotBlank()) {
                val plainNotes = release.body
                    .lineSequence()
                    .map { line -> line.trimStart('#', ' ').replace("**", "").replace("`", "") }
                    .joinToString("\n")
                    .trim()
                Text(
                    plainNotes.take(260) + if (plainNotes.length > 260) "..." else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (updateState.availableApkAsset != null || updateState.readyApkFile != null) {
                    Button(
                        onClick = onDownloadInstallApk,
                        enabled = !updateState.downloadingApk,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            if (updateState.readyApkFile != null) "安装 ${release.tagName}"
                            else "下载并安装 ${release.tagName}",
                            maxLines = 1
                        )
                    }
                }
                OutlinedButton(onClick = { openBrowser(release.htmlUrl) }) {
                    Text("浏览器下载", maxLines = 1)
                }
            }
        }
        updateState.availableHotfix?.let { manifest ->
            Button(
                onClick = onApplyHotfix,
                enabled = !updateState.applyingHotfix,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("应用资源补丁 #${manifest.patchVersion}", maxLines = 1)
            }
        }
        if (updateState.activeHotfix != null) {
            OutlinedButton(
                onClick = onClearHotfix,
                enabled = !updateState.applyingHotfix,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("清除本地热补丁（回退内置）", maxLines = 1)
            }
        }
        Text(
            "提示：覆盖安装新版 APK 后，请在系统设置确认「无障碍服务」仍处于开启状态。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GroupedConfigCard(
    title: String,
    summary: String,
    content: @Composable ColumnScope.() -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = content
            )
        }
    }
}

@Composable
private fun ConfigSwitchRow(
    label: String,
    checked: Boolean,
    subtitle: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ConfigStepperRow(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onValueChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { onValueChange((value - 1).coerceIn(min, max)) }) { Text("−") }
        Text("$value", modifier = Modifier.padding(horizontal = 10.dp))
        OutlinedButton(onClick = { onValueChange((value + 1).coerceIn(min, max)) }) { Text("＋") }
    }
}
