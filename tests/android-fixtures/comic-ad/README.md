# 开屏跳过回归样例

在工作区的 Android Build Shell 中进入 KongyeFloat 工程目录，执行 `python scripts\build-comic-ad-fixture.py`。独立 APK 位于 `build\comic-ad-fixture\fixture.apk`。开屏样例不需要漫画图片。样例只包含本地界面，不能用它推算真实广告跳过率。

先用 `adb devices` 确认测试设备，在以下命令中替换 SERIAL。确认空叶无障碍服务已连接、总开关和样例的单独开关已开启。每一轮先回桌面，等一秒，再单独启动样例以重置窗口。仅在首次安装或更新样例时执行安装命令。

```bat
adb -s SERIAL install -r build\comic-ad-fixture\fixture.apk
adb -s SERIAL shell input keyevent HOME
adb -s SERIAL shell am start -W -S -n com.kongye.comicad.fixture/com.kongye.fixture.AdActivity --es mode late-timer
adb -s SERIAL shell run-as com.kongye.comicad.fixture cat files/result.txt
```

将 `late-timer` 换成目标模式。延迟样例在启动后约 1.8 秒更新，建议在 4 秒后读取结果。漏跳或拒绝用例复测时等满 11 秒。只统计样例始终在前台且无障碍保持绑定的轮次。

测试 normal、delayed、retry、late-* 和两个 navigate 模式时，可在启动命令末尾加 `--ez english true`，将按钮改为英文。先在空叶总开关关闭时跑对照组，再打开总开关测试。若关闭时仍收到点击，说明有其他输入来源。此时不能仅凭样例结果认定空叶点击成功或发生了误触。调试版可用 `adb -s SERIAL logcat -d -s KongyeAdSkip:D` 核对样例包名、拒绝原因和 ACTION_CLICK 记录。

normal、retry 和 late-* 支持额外的加载时间。例如在启动命令末尾加 `--ei loadingMs 5000`，让按钮在同一个窗口内延迟 5 秒出现。late-* 的 1.8 秒从按钮出现时开始计算，读取结果时也要加上加载时间。默认加载时间为零。

| 模式 | 操作 | 期望最终结果 |
| --- | --- | --- |
| normal、delayed、retry | 分别验证正常、延迟出现整个按钮、忽略第一次点击 | AD_SKIPPED |
| late-timer | 裸“跳过”延迟补上倒计时，广告标记始终存在 | AD_SKIPPED |
| late-marker | 跳过按钮和倒计时始终存在，延迟补上独立广告标记 | AD_SKIPPED |
| late-conflict | “查看详情”与跳过文字冲突，稍后移除描述 | CONFLICT_CLEARED |
| navigate | 看到 LIST_READY 后约 1.5 秒点画面中心，打开同包 VideoActivity | VIDEO_READY |
| navigate-inline | 同上，在同一个 Activity 内切换到视频页 | VIDEO_READY |
| home-splash | 滚动首页在 1.1 秒后被完整替换，同窗口中只剩独立广告标记和跳过倒计时按钮 | AD_SKIPPED |
| home-scroll | 同样延迟出现标记和按钮，底下的滚动首页仍可见 | BLOCKED_READY |
| home-click | 确认 HOME_READY 且样例仍在前台，启动约 1.5 秒后点一次首页中心，进入与 home-splash 相同的画面 | BLOCKED_READY |
| home-timer | 滚动首页被完整替换，按钮有倒计时，页面没有广告标记 | BLOCKED_READY |
| replace | 首次点击后用同名同位置新控件替换旧按钮 | FIRST_ONLY |
| conflict、login、privacy、permission、promotion、timer、parent | 拒绝矛盾、敏感页面、无证据倒计时及父容器 | WAITING |

导航用例只在确认样例的视频列表位于前台时点击中心，不点右上角。再等至少两秒，确认已进入视频播放页。可将首次点中心的时机延至启动 11 秒后做对照。`LIST_READY` 仍在说明没有成功切页，不能计为通过。`EARLY_CLICK`、`AD_ENTERED` 和 `VIDEO_CLICKED` 都是错误点击。若只得到 `TIMER_READY` 或 `MARKER_READY`，说明新证据出现后按钮未被点击。

四个 `home-*` 样例用空叶调试版运行。调试版将本样例的 AdActivity 映射到淘宝启动页的观察规则，正式版只针对淘宝实际入口。可先跑一次 `home-splash`，核对日志中有 `waiting-for-splash` 和同窗口的两次候选确认。

四个样例都在同一窗口内切换内容，初始结果为 `HOME_READY`，首页可滚动但不会自动滚动。除 `home-click` 外，全程不触屏。按钮依次显示「跳过 3」「跳过 2」「跳过 1」，出现 3 秒后自然消失。启动 5 秒后读取结果，若手动点击较晚则从点击后再等 4 秒。正例显示按钮时写入 `AD_READY`，未点击便超时会写入 `AD_MISSED`。负例在展示按钮后写入 `BLOCKED_READY`，若发生误点则保留 `AD_ENTERED`。仍为 `HOME_READY` 表示场景未切换，不能判为通过。

另跑一次 `home-splash` 作为手动滚动对照。确认样例在前台且显示首页后，在 1.1 秒内滑动首页。应停止检测，按钮自然消失，结果为 `AD_MISSED`，空叶没有发出点击。
