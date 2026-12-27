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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.overlay.FloatingWindowService
import com.yourstudy.fufu.demo.ui.MainViewModel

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
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // B2：冷启/热启的 auto_run 标记由 Compose 一次性消费后清除，统一走 requestRun
    LaunchedEffect(pendingAutoRun) {
        if (pendingAutoRun) {
            onAutoRunConsumed()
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

    // 从无障碍设置页返回时：若是为了跑脚本而开启的，由 ViewModel 决定自动续跑
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onAccessibilityReturned()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("麦芬小助手") }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 环境状态灯（运行前需要两项都 ✓，缺哪项点运行时会自动引导）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    if (state.projectionReady) "投屏 ✓" else "投屏 ✗",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!state.projectionReady) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    if (state.inputServiceReady) "无障碍 ✓" else "无障碍 ✗",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!state.inputServiceReady) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface
                )
            }

            // B4：分组配置卡片（打工组 / 战斗组 / 旅团组 / 日常组 / 其他组）
            WorkGroupCard(cfg = cfg, onUpdate = viewModel::saveConfig)
            BattleGroupCard(cfg = cfg, onUpdate = viewModel::saveConfig)
            GuildGroupCard(cfg = cfg, onUpdate = viewModel::saveConfig)
            DailyGroupCard(cfg = cfg, onUpdate = viewModel::saveConfig)
            OtherGroupCard(cfg = cfg, onUpdate = viewModel::saveConfig)

            // 脚本控制
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Button(
                    onClick = { viewModel.requestRun("手动点击") },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (state.loading) "⏳ 处理中..." else "▶ 运行脚本")
                }
                OutlinedButton(
                    onClick = { viewModel.stopScript() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("⏹ 停止")
                }
            }

            OutlinedButton(
                onClick = {
                    if (FloatingWindowService.hasOverlayPermission(context)) {
                        FloatingWindowService.start(context)
                        (context as? Activity)?.moveTaskToBack(true)
                    } else {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("🪟 启动悬浮窗（可回桌面控制脚本）")
            }

            // 错误提示
            state.error?.let {
                Text(
                    "⚠️ $it",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider()

            Text("执行日志：", style = MaterialTheme.typography.titleSmall)
            val logScroll = rememberScrollState()
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 320.dp)
                    .clip(RoundedCornerShape(8.dp)),
                color = Color(0xFF1E1E1E)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(logScroll)
                        .padding(8.dp)
                ) {
                    if (logs.isEmpty()) {
                        Text(
                            "（点运行脚本开始）\n" +
                                "缺授权会自动引导；报错会如实显示在这里。",
                            color = Color(0xFF888888),
                            fontSize = 13.sp
                        )
                    } else {
                        // 纯 ASCII 前缀 + 只渲染最近 200 行：emoji 前缀曾触发 Compose
                        // 固有宽度测量在框架 Layout 的 span 转换崩溃（2026-12-11 实测进程死）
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
            // 日志新增时自动滚到底
            LaunchedEffect(logs.size) {
                if (logs.isNotEmpty()) {
                    logScroll.animateScrollTo(logScroll.maxValue)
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
    val summary = "托管${if (cfg.autoHosting) "开" else "关"} · 邀固定复开 · 喊话" +
        if (cfg.doShout) "${cfg.shoutRepeatCount}次/${cfg.shoutIntervalSec}s" else "关"

    GroupedConfigCard(title = "打工组", summary = summary) {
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
            onValueChange = { onUpdate(cfg.copy(shoutPrefix = it)) },
            label = { Text("喊话前缀（可选，拼接在正文前）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = cfg.shoutText,
            onValueChange = { onUpdate(cfg.copy(shoutText = it)) },
            label = { Text("喊话文案") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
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
            subtitle = "消耗旅团树叶一键购买推荐商品，默认关",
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
    val summary = "资源${mark(cfg.doResource)} · 摸鱼${mark(cfg.doMoyu)} · 强化${mark(cfg.doEquip)} · 放技${mark(cfg.doActiveSkillCast)} · 手册${mark(cfg.doHandbookClaim)} · 定时${mark(cfg.autoDaily)}"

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
            subtitle = "不限金额直接一键购买自选商品，默认关",
            checked = cfg.doHamsterShop,
            onCheckedChange = { onUpdate(cfg.copy(doHamsterShop = it)) }
        )
        ConfigSwitchRow(
            label = "摸鱼日常（撸芙芙×10）",
            checked = cfg.doMoyu,
            onCheckedChange = { onUpdate(cfg.copy(doMoyu = it)) }
        )
        ConfigSwitchRow(
            label = "装备强化（最左武器部位强化1次）",
            checked = cfg.doEquip,
            onCheckedChange = { onUpdate(cfg.copy(doEquip = it)) }
        )
        ConfigSwitchRow(
            label = "装备洗炼（最左武器洗炼1次并保留原有）",
            subtitle = "不替换原属性词条，默认关",
            checked = cfg.doEquipRefine,
            onCheckedChange = { onUpdate(cfg.copy(doEquipRefine = it)) }
        )
        ConfigSwitchRow(
            label = "装备熔炼（低阶套装转化）",
            subtitle = "按游戏内默认勾选品质点击转化，默认关",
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
            label = "升级技能·重置左上技能（破坏性，默认关）",
            subtitle = "固定点击重置后回升（跨职业通用），弹窗警告可能升不到原等级",
            checked = cfg.doSkillResetUpgrade,
            onCheckedChange = { onUpdate(cfg.copy(doSkillResetUpgrade = it)) }
        )
        ConfigSwitchRow(
            label = "星途强化（稚星道途，默认关）",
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
private fun GroupedConfigCard(
    title: String,
    summary: String,
    initiallyExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (expanded) "▼ $title" else "▶ $title",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    content = content
                )
            }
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
