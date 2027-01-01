# JinkraCreative

自由创造服的安全限制：防火防爆、禁用危险物品、实体和红石上限、指令白名单。

## 要求

Paper 1.21 以上（Leaf、Purpur 等同系核心也可以），Java 21 以上。

## 说明

让陌生人放心进创造服：

- **防火防爆**：不能放火，火不蔓延，TNT、末影水晶、闪电都不起作用。营火和蜡烛可以点。
- **禁用物品**：命令方块、刷怪笼、TNT、凋灵刷怪蛋等，管理员也不能拿、不能放、不能用。
- **数量上限**：每个区块的生物、盔甲架和展示框、船和矿车、掉落物各有上限，整个世界的生物也有总数上限。
- **红石限速**：一个区块每秒的红石变化太多，就暂停这个区块的红石，并提醒附近的人。
- **指令白名单**：普通玩家只能用、也只看得到名单里的指令。`minecraft:xx` 这种写法绕不过去。
- 进服自动切到创造模式。没有 `jinkracreative.build` 权限的人固定为冒险模式，只能参观，给了权限马上就能建造，不用重进。这个权限默认所有人都有，要限制游客就在权限插件里去掉。

| 指令 | 作用 | 权限 |
| --- | --- | --- |
| `/spawn` | 回到出生点 | 所有人 |
| `/goto 玩家`、`/tpto 玩家` | 传送到别人身边 | 所有人 |
| `/jcreative reload` | 重新读取配置 | `jinkracreative.admin`，默认 OP |

有 `jinkracreative.anycommand` 权限的人不受指令白名单限制，默认 OP 有。各项上限和名单在 `plugins/JinkraCreative/config.yml`。

`示例` 文件夹里是配套的设置，按需要修改后在控制台执行：`世界设置.txt` 是游戏规则，`权限.txt` 是 LuckPerms 里创世神和 Axiom 的权限。

## 安装

从 [Releases](https://github.com/Jinkra/JinkraCreative/releases) 下载 `JinkraCreative.jar`，放进服务器的 `plugins` 文件夹，重启。

## 编译

需要 JDK 25 以上。把依赖放进 `libs` 文件夹：

- `libraries`：启动过一次的 Paper 或 Leaf 1.21.11 服务端生成的依赖文件夹，整个复制过来

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1 -Jdk "JDK 所在的文件夹"
```

成品是 `dist\JinkraCreative.jar`。

© Made by [Jinkra](https://jinkra.slatt.cn)
