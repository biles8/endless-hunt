# Touhou Maid: Endless Hunt / 车万女仆：不死不休

车万女仆的附属玩法：定期派出成群结队的「袭击女仆」追杀玩家。

An addon for **Touhou Little Maid** that sends waves of hostile raider maids to hunt you down.

## 前置 / Requirements

| 模组 | 版本 |
|---|---|
| NeoForge | 21.1.x |
| Minecraft | 1.21.1 |
| 车万女仆 Touhou Little Maid | 1.5.3+ |
| 爱憎分明 Love & Loathe (callresponse) | 2.2.5+ |

> 爱憎分明只在 CurseForge 上：
> https://www.curseforge.com/minecraft/mc-mods/touhou-little-maid-love-loathe

## 功能 / Features

- 袭击：10 天保护期后每 5 天 20% 概率，或 `/foxraid spawn`
- 红色血条、10 秒预警、号角
- 袭击女仆 / 入魔酒狐 / 弓箭女仆 / 自爆女仆
- 队伍跟随、被卡 10 秒挖方块、会开门
- 拆弹剪、自爆女仆、进食回血、恶意等级成长
- 专属创造物品栏

## 构建 / Building

本项目不依赖 Gradle，使用 javac 直接编译：

1. 准备 JDK 21
2. 依赖：NeoForge 21.1.x、车万女仆 1.5.3、爱憎分明 2.2.5
3. 参考 `BUILD.md`

## 指令 / Commands

```
/foxraid spawn [数量] [入魔数]
/foxraid archer      生成 1 只弓手（测试）
/foxraid bomber      生成 1 只自爆女仆（测试）
/foxraid clear       清场
/foxraid auto on|off 开关自动袭击
```

## 版权 / Credits

- 袭击女仆继承自爱憎分明的复仇女仆，复用其渲染、装备与阵营逻辑
- 车万女仆、爱憎分明的模型贴图版权归各自作者
- 本模组代码：MIT