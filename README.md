# Map's aim core

> Minecraft **1.21.11 / 26.3** / Fabric 纯客户端模组：把 CS2 的准星、移动与灵敏度手感搬进 MC。
>
> mod id `aimcore` · 作者 sd_dt · 版本 1.12.2

这是我自己在用的一个练习/调参向模组，所有数值都尽量对齐 CS2 官方 cvar 与社区实测数据，
不做「数值碾压」，只在 MC 的原生物理框架里换一套 Source 引擎的移动曲线。

---

## 功能

### 准星（CS2 原版像素模型）

- 5 种样式（静态十字 / 静态点 / 动态十字 / 动态点 / 空心方块）、T 形、中心点、描边 / 阴影、16 色 + 独立轮廓色 + 透明度。
- **尺寸单位 = CS 像素**，按 `refHeight`（对应 CS 的 `cl_crosshair_screen_height`）等比换算到当前物理分辨率；
  渲染走物理像素级矩阵缩放，GUI scale=3 时 2px 也画得出来，不会因为取整撑大一倍。
- **CS2 Share Code 导入**：`CSGO-XXXXX-XXXXX-XXXXX-XXXXX-XXXXX`（v3，base-57 + 校验和 + 全部位域），
  style / 颜色 / gap / length / thickness / 动态扩散参数 / screen_height 全解析。
- **模组自有分享码** `macmc-` + 14 字符（84 位紧凑位流），不含个人环境设置，只编外观。

### CS 移动（Mixin 注入 `LivingEntity.travel`）

- 完整 Source 模型：地面 `Friction → Accelerate`，空中 `AirAccelerate`（wish 投影上限 30 hu/s），
  空中零水平阻尼 —— 所以松开前进键动量天然保持，AD 旋转跳能加速。
- 参数默认取 CS2 官方值：`sv_friction 5.2`、`sv_accelerate 5.5`、`sv_stopspeed 80`、`sv_maxspeed 320`、`sv_airaccelerate 12`。
  这些 `sv_*` 滑条默认收在 CS 移动页的 **开发者选项** 里，打开开关才会显示。
- 速度上限为绝对水平速度（默认 `320 hu/s × 1.10 ≈ 6.7 格/秒`），且在 `travel` HEAD 无条件夹一次，
  突进附魔这类外部注入的速度也绕不过去。
- 潜行 / 用物 / 方向性减速沿用原版 `movementInput`，冰面摩擦按 `(1 - slipperiness) / 0.4` 复现。
- 起跳当 tick 不扣地面摩擦（保证跳跃高度 ≥ 1 格），疾跑跳的 +0.2 水平冲量会被剥掉。

### 灵敏度换算

- MC 的灵敏度是三次曲线 `deg/count = 1.2 × (0.6·sens + 0.2)³`，这里按反解换算，不是线性比。
- 内置多游戏 yaw 常量（0.022 Source 血统 / 0.070 Valorant / 0.0066 OW-CoD 血统 / R6 / Fortnite / PUBG），
  输出 `deg/count`、`eDPI`、`cm/360`，超范围会红字提示。

### 瞄准计时 / 瞄准大师

- 按实体类型记录「从开镜到命中的毫秒数」，白名单逐条可编辑（实体 / 关键词 / 玩家名精确匹配），
  面板位置可调，底部两行显示实体中英文名。
- 兼容 azusa 的 `AIM_OPTIONS` 面板；F8 打开设置（走 Fabric KeyBinding，可视化改键模组可改）。

---

## 安装

1. 装 **Fabric Loader 0.20.1+**，以及对应版本的 **Fabric API**。
2. 从 [Releases](https://github.com/sd-dt/maps-aim-core/releases/latest) 下载对应版本号的 jar（`aimcore-<版本>+1.21.11.jar` 或 `aimcore-<版本>+26.3.jar`），丢进 `mods/`。
3. 进游戏按 **F8** 打开设置（走 Fabric KeyBinding，可视化改键模组可改这个键）。

只装一个准星模组：本模组会自动关掉其它准星模组，但仍建议把它们从 `mods/` 移走，避免同 id/同注入点冲突。
升级前先关游戏——旧 jar 被 JVM 锁住时删不掉，两个同名 mod id 并存会直接启动失败。

## 构建

只用 JDK 21 + PowerShell，不依赖 Gradle：

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1 -Version 1.12.0
```

流程：`javac` 直接编译 yarn 名源码 → 自带 `tools/Remap2` 做 yarn→intermediary 重映射 → 打 jar → 复制进实例 `mods/`。

### 26.3 构建

26.3 的源码在 `src263/`（全部改用官方名 mojmap，无需 Remap），用 JDK 25：

```powershell
powershell -ExecutionPolicy Bypass -File .\build263.ps1
```

脚本里要改的是 `$JDK`（JDK 25 的 bin 目录）、`$MC`（26.3 客户端 jar）与 `$MODS`（26.3 实例的 mods 目录）。产物为 `out\aimcore-1.12.2+26.3.jar`。

### 准备依赖（`libs/`，不入库）

`build.ps1` 会把 `libs\*.jar` + `libs\fabric-api-split\*.jar` + `stub-classes` + merged MC jar 一起当 classpath，需要自备：

| 需要 | 说明 |
| --- | --- |
| `minecraft-merged-*.jar` | 由 Fabric loom 生成的 **yarn 名** merged jar（源码里直接写 yarn 类名） |
| `fabric-api-*` | 拆包后的 fabric-api 模块 jar，放 `libs\fabric-api-split\` |
| `asm-*.jar` | Remap2 依赖 |
| `gson-*.jar` | Remap2 依赖（缺了会 `NoClassDefFoundError: com/google/gson/JsonParser`） |
| `joml-*.jar` | 准星渲染用到 `Matrix3x2fStack` |

`mappings.json` 已随仓库提供（yarn → intermediary 全量映射，单行 JSON，约 12 MB）。

### build.ps1 里要改的两处本机路径

```powershell
$JDK = 'C:\Program Files\BellSoft\LibericaJDK-21\bin'   # 你的 JDK 21
# 以及文件末尾的 $MODS 部署目标（你的 .minecraft\versions\<实例>\mods）
```

> 部署前先关游戏，否则旧 jar 被锁删不掉，两个同 id jar 并存会启动失败。

---

## 目录

```
src/main/java/dev/sd_dt/aimcore/
  AimCoreMod.java              入口、HUD 注册、自动关其它准星模组
  CrosshairRenderer.java       准星绘制（物理像素级）+ 动态扩散 + F8
  CrosshairConfig.java         全部配置（config/aimcore.json）
  CrosshairCode.java           macmc- 自有分享码
  CrosshairConfigScreen.java   准星设置页
  CsImportScreen.java          CS2 Share Code 导入
  SensitivityCalc.java         灵敏度三次曲线换算
  SensitivityScreen.java       灵敏度页
  mixin/CsTravelMixin.java     CS 移动核心（travel 注入）
  mixin/CrosshairMixin.java    拦截原版准星
  ...
tools/       Remap2（yarn→intermediary）
_sim.py      移动模型数值复核（地面加速 / 跳跃 / 冰面 / 急停）
_sim2.py     急停与滑行时间线
_cs2code.py  CS2 分享码解码校验
开发记录.md   逐版本改动与根因分析（含反编译证据）
```

---

## 数值来源

- CS2 cvar 默认值：[Valve Developer Community · CS2 console variables](https://developer.valvesoftware.com/wiki/List_of_Counter-Strike_2_console_commands_and_variables)
- Source 移动公式：`CGameMovement::Friction / Accelerate / AirAccelerate`（Valve SDK）
- CS2 准星分享码位域：[gist BeepIsla/cs2_crosshair_v3.py](https://gist.github.com/BeepIsla/a9fc08e8987352d82c84798b036eedad)
- 准星像素与分辨率关系：[swap.gg · CS2 crosshair settings](https://swap.gg/blog/cs2-crosshair-settings)、[prosettings.net · donk](https://prosettings.net/players/donk/)

## 已知限制

- **只做客户端**，服务器上不会生效也不会被识别；但移动曲线会改变你的实际位移，上别人服务器前请自己确认规则。
- `travel` 注入用 `require = 0`，MC 小版本改了 `method_6091` 签名会静默降级成原版移动（不会崩，但 CS 手感消失）。
- 冰面按 `(1 - slipperiness) / 0.4` 近似复现，与原版 `slip³` 项不完全一致，冰上急停会比原版滑。
- 灵敏度只覆盖单一 yaw 常量的游戏；Battlefield、PUBG 各倍镜、手柄不在范围内（一个常量算错不如不算）。
- 准星尺寸依赖 `refHeight`：导入 CS2 分享码时用码里的 `screen_height`，手动改尺寸记得同步参考高度，否则换分辨率会偏大/偏小。
- 源码分两套：`src/main`（1.21.11，yarn 名 + Remap2）与 `src263/`（26.3，官方名，直接 javac）；其它版本需要自己改源码与映射。

## 许可

[MIT-NC](./LICENSE)。仅供个人练习与本地测试使用，请自行确认所在服务器的规则。
