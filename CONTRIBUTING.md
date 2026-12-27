# 贡献与维护指南（CONTRIBUTING）

感谢你有兴趣参与 **麦芬小助手（MuffinAssistant）** 的维护、修模板或提 PR！本文档旨在让你不翻遍整个仓库，也能快速上手并避开踩过的坑。

---

## 1. 本地开发与构建

- **Windows 路径注意**：请将仓库放在纯 ASCII 路径下（如 `C:\dev\MuffinAssistant`），防止 Gradle JVM 单测工作进程因中文路径出现异常。
- **常用命令**：
  ```bash
  # 运行 JVM 单测 + 构建 Debug APK
  ./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon

  # 运行设备端轻量识别测试（警告：会卸载重装并清空 DataStore 配置）
  ./gradlew :app:connectedDebugAndroidTest --no-daemon
  ```
- 安装或覆盖安装后，若无障碍服务被系统断开，请在「系统设置 → 无障碍 → 麦芬小助手」重新开关一次。
- 抓取脚本日志：
  ```bash
  adb logcat -d -s ScriptEngine:I AutoInputService:I
  ```

---

## 2. 目录速览

```text
app/src/main/
├── assets/
│   ├── recognition/muffin_recognition.json   # 声明式识别参数配置
│   └── templates/muffin/                     # 720×1280 无损 PNG 模板（当前 117 张）
└── java/com/yourstudy/fufu/demo/
    ├── MainActivity.kt                       # Compose 入口与页签卡片 UI
    ├── data/config/MuffinConfigRepo.kt       # MuffinConfig + DataStore 读写与 sanitize
    ├── data/image/                           # CoordinateMapper / ImageFinder / RecognitionRegistry
    ├── data/input/AutoInputService.kt        # 无障碍点击/滑动/输入
    ├── data/ocr/                             # ML Kit 中文 OCR 封装与纯函数解析
    ├── data/overlay/                         # FloatingWindowService & HudFormatter
    ├── data/update/                          # HotfixManager / AppUpdater / UpdateHttp
    ├── script/                               # PageDetector / ScriptDSL / ScriptEngine / SampleScripts
    ├── script/tasks/                         # 14 个独立任务模块与 TaskNav 导航收敛
    └── ui/MainViewModel.kt                   # 状态流、防抖持久化与运行入口
```

---

## 3. 新增一个日常任务的 5 个步骤

1. **编写任务模块**：在 `script/tasks/` 新建或扩充 `XxxTasks.kt`，务必遵守 **「主城进 → 主城出」** 边界契约（结尾调用 `TaskNav.convergeToTown` 收敛，避免污染下一模块）。
2. **注册配置开关**：
   - 在 `MuffinConfigRepo.kt` 增加字段、DataStore key、默认值与 `sanitize` 边界裁剪（消耗资源/破坏性开关默认必须为 `false`）；
   - 如为文本/数字输入项，在 `MainViewModel.kt` 的 `textLikeOnlyChanged` 中加入防抖字段；
   - 在 `MainActivity.kt` 对应页签卡片添加开关/输入控件；
   - 在 `SampleScripts.kt` 接入执行顺序（如有需要同步更新 `WorkLoopTasks.hasAnyDailyTask`）。
3. **裁切并验证模板**：放入 `assets/templates/muffin/`，确保在目标正样本高分、无关页面负样本低分后再入库（见第 4 节）。
4. **配置 ROI 与点击**：
   - 搜索区域优先使用 `RelativeRect.fromBase720(x, y, w, h)` 或 `RelativeRect(...)`；
   - 模板命中后优先 `.click()`（命中中心已是设备像素，禁止再经过 `CoordinateMapper`）；
   - 尽量避免新增无依据的绝对像素 `tap()`，若暂需固定坐标，请注明来源分辨率与相对按钮位置。
5. **补齐测试清单**：
   - 将新增模板文件名登记到 `app/src/androidTest/.../RecognitionLightweightDeviceTest.kt` 的资产解码清单；
   - 在 `app/src/test/.../B4TaskStructureTest.kt` 或新建单测中验证任务开关、边界裁剪与安全门控。

---

## 4. 模板替换与重裁 Checklist

- [ ] 使用无损 PNG（基于 `adb shell screencap -p` + `adb pull`，不要用二次压缩的聊天截图）。
- [ ] **只裁稳定内芯**：避开会随赛季/背景/文字波动的边框、数字与发光特效（例如副本「队伍」旗标需避开亮暗背景差异）。
- [ ] **正负样本打分对比**：用 `TM_CCOEFF_NORMED` 在至少 1 张正样本和若干常见负样本（主城、结算、大厅、弹窗）上确认分数有明显断层。
- [ ] 同步确认该模板是否在 `RecognitionLightweightDeviceTest.kt` 解码清单中登记。
- [ ] 提交截图到 Issue/PR 前，务必打码或裁掉玩家昵称、UID 等个人信息。

---

## 5. 关键设计护栏（「为什么不能随便删」）

> 接手或重构代码前，请先看清这几条踩过真机坑才定下来的护栏：

1. **为什么主城判定要「四重锚定」？**
   只看底部「冒险」页签（`tab_adventure.png`）在暗遮罩弹窗、挂队态甚至部分副本战斗画面都会误命中，导致脚本在秘境里误以为身处主城而跳过后续步骤。因此 `PageDetector` 要求同时满足：亮度门控 + 无右侧「正在组队」气泡 + 无副本「队伍」旗标 + 单人主城正锚（`btn_tuoguan` / `icon_trial_a`）。
2. **为什么不能只靠灰度 `TM_CCOEFF_NORMED` 判断按钮是否可点？**
   OpenCV 归一化相关匹配对亮度不敏感：灰态禁用的「开始」按钮仍可打出 `0.987`，旧暗态模板甚至可打出 `0.999`。关键状态按钮（如「同意」「开始匹配」「一键全赞」「升级」）必须叠加 RGB **颜色门控**，或使用专用紧裁状态模板（如 `btn_ball_push_1of1.png`）。
3. **为什么红点找色必须紧容差且避开文字？**
   `ImageFinder.findColor` 使用 **Manhattan 距离（`<= tolerance * 3`）** 与采样步长 **`step = 8`**。若把红点 `#F56042` 容差放宽到 `45`，深棕文字 `RGB(124,99,71)` 会被误判成红点；因此红点需使用紧容差（如 `tolerance = 25`）并把 ROI 收在文字上方。
4. **为什么 6 人恶龙半满房（如 `3/6`）不能只看空槽就退房？**
   6 人房上排有 3 人、下排全空时，同样会命中 3 张「等待加入」铭牌。必须叠加房主专属的「开始匹配」**亮蓝门控（`0xFF6584B9`，非房主灰禁用态为 0 点）**，确保只有在自己已成为房主且下排全空时才触发空房离队。
5. **为什么共享页面要在进出两处对称收敛？**
   像冒险手册全部页签与旅团任务共用的书本界面 `panel_book_open.png`，必须同时在 `TaskNav.convergeToTown` 和 `LaunchTasks.waitUntilPage(TOWN)` 两处处理，否则中途失败或启动校准时会卡在子页。
6. **为什么付费与退队门控不可放宽？**
   - 免费礼包 / 免费购买模板阈值保持 `>= 0.97`；
   - 星辰同行领奖 ROI 严禁越过左侧免费轨（`x <= 365`）；
   - 退队/放弃弹窗必须经 OCR 白/黑名单门控（`IfTextMatchGateStep`）拦截购买/消耗/重置/解散/分解等危险词；
   - 战斗结算退队前先清离线/胜利/奖励弹窗，并保留重开「正在组队」浮窗离队兜底。
7. **为什么真机适配不只是重裁图？**
   虽然 `CoordinateMapper` 已对 `tap()` / `swipe()` / `longPress()` 做宽/高缩放、`PreparedTemplate` 已按 `assetScale` 缩放模板，但 `tasks/*.kt` 里仍有约 `275` 处基准坐标点击。同比例 `9:16` 问题不大；遇到 `19.5:9` / `20:9` 全面屏、挖孔与导航条时，按轴独立拉伸会导致偏移。长期解法是逐步迁向**模板相对偏移 / 边缘锚点 + 安全区**。

---

## 6. 调试建议与 PR 约定

- **单模块验证**：真机排查某个任务时，只开启待测板块开关（其余保持关闭），跑完核对 `ScriptEngine` 日志并恢复开关。
- **PR 范围**：尽量一次 PR 只解决一个问题或新增一个模块；涉及逻辑改动请附 `./gradlew :app:testDebugUnitTest --no-daemon` 结果；涉及游戏界面改动请说明验证环境（模拟器/机型、分辨率、DPI）。
- **协议**：提交给本仓库的贡献默认按 [GPL-3.0](LICENSE) 协议开源。

---

## 7. 发布第 1 层资源热补丁说明

- 若仅修复模板图或 `muffin_recognition.json`，可在 GitHub 创建标签为 **`hotfix-latest`** 的 **pre-release（预发布）**（避免影响正式版 `/releases/latest`），上传 `patch.zip`（仅含 `templates/<路径>.{png,webp,jpg,jpeg}` 或 `recognition/muffin_recognition.json`）与 `manifest.json`（`baseVersionCode` 须与目标 APK 的 `versionCode` 一致，例如 `v2.1.0` 为 `6`）。
