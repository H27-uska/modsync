# modsync — Minecraft 1.20.1 Forge 联机模组同步

联机前把两边的 `mods` 对齐，省得因为“mod 不一致”被服务器踢出来。

- 房主在游戏里开一个带 6 位配对码的小服务；
- 客机填地址 + 配对码，比对“缺少 / 内容不同 / 多余”；
- 客机一键对齐：缺的下载到暂存区，多的排进待办队列；
- 客机退出游戏后，由独立小进程完成替换（只备份，不删除），下次启动即可进房。

> 适用版本：Minecraft **1.20.1** + Forge **47.4.3**（`loaderVersion [47,)`）。
> 客户端 mod（`clientSideOnly=true`），房主和客机都需要安装。

## 下载

不用自己编译，直接下 Release 里的 jar：

- **https://github.com/H27-uska/modsync/releases/latest** → `modsync-1.0.0.jar`
- Release 由 GitHub Actions 从当前源码编译，产物 SHA-256：`BE237A33...AA77D`（完整值见 Release 页面）

> 本地手工构建的 jar 和 CI 构建的 jar 字节可能略有不同（javac 版本差异），但自测结果一致（21/21）。

## 功能

| 功能 | 说明 |
| --- | --- |
| 房主共享 | 生成“启用中 jar + SHA-256”清单，TCP 服务默认 4455，占用则顺延到 4464，6 位配对码 |
| 差异检查 | 按“相对路径（大小写不敏感）+ SHA-256”比对，结果写 `config/modsync/last-diff.txt` |
| 一键对齐 | 二次确认后下载缺失/不同版本到 `modsync-staging`，生成 `config/modsync/pending.tsv` |
| 退出后应用 | 独立 JDK 进程等游戏退出，把多余的移到 `mods-disabled-by-modsync`，把缺的放进 `mods` |
| 保留清单 | `config/modsync/keep.txt` 一行一个 modid 或 jar 名，避免客户端专属 mod 被移出 |
| 日志与兜底 | `apply.log`、`apply-result.txt`、`manual-apply.txt`（自动应用失败时的手动命令） |

## 安装

把 `modsync-1.0.0.jar` 放进对应版本的 `mods` 文件夹，重启游戏：

```
.minecraft/versions/1.20.1-Forge_47.4.3/mods/modsync-1.0.0.jar
```

## 使用

1. **房主**：进世界 → Esc → 右上角“模组同步” → 开启共享，把“地址 + 配对码”发给对方。
2. **客机**：主菜单 → 多人游戏 → 右上角“模组同步” → 填地址和配对码 → 检查差异。
3. 点“一键对齐”：第一次点只是确认（按钮变成“确认对齐”），再点一次才开始下载/排队。
4. 等面板显示“已排队”，**正常退出游戏**，等 10~30 秒，`config/modsync/apply-result.txt` 出现“应用完成”。
5. 重新启动游戏，进房。

## 限制

- 只同步 `mods` 里的 `.jar`；**不同步** `config`、`tacz` 枪包、资源包、光影、地图、存档。
- 以房主为准：客机多出来的“必须同步”mod 会被移进 `mods-disabled-by-modsync`（只备份，可手动移回）。
- Windows 下游戏运行时会锁住 jar，所以替换只能在退出游戏后做；**不会自动重启游戏**。
- 不双向补齐：客机不会把 mod 传给房主。
- 客户端专属判定保守：只认 `__FORGE_clientSideOnly=true` 或 `displayTest` 为 `IGNORE_ALL`/`NONE`；其余一律按“必须同步”处理。可用 `keep.txt` 调整。
- 两边首次都要手动安装本 mod。

## 构建

需要 **JDK 17** 和 **Gradle 8.1.1**（ForgeGradle 6）：

```bash
export JAVA_HOME=/path/to/jdk17
gradle build --no-daemon
```

产物：`build/libs/modsync-1.0.0.jar`（reobf 后，可直接安装）。

## 自测

```bash
java -cp build/libs/modsync-1.0.0.jar com.modsync.selftest.SelfTest
```

覆盖清单往返、缺失/多余/大小写路径、可选文件、下载 SHA 校验、队列、应用器等 21 项检查。

## 目录

```
src/main/java/com/modsync/
  ModSyncMod.java        入口，给暂停菜单/多人界面加按钮
  ui/ModSyncScreen.java  面板：共享、检查、对齐、启动应用器
  mod/ForgeManifest.java 从 Forge ModList 生成清单
  core/                  清单、哈希、扫描、差异、队列、协议、服务端/客户端
  agent/ApplyAgent.java  纯 JDK 的退出后应用器
  selftest/              自测
docs/                    使用说明、验收记录、自测输出
```

## 验收状态

- 构建：`BUILD SUCCESSFUL`（本地 Gradle 8.1.1 + JDK 17）
- 自测：21/21 通过，退出码 0
- 已安装到作者的 1.20.1 实例
- GitHub Actions：`build` 成功，自动发布 Release v1.0.0（`modsync-1.0.0.jar`，63953 字节）
- **未验证**：真实客户端内点击面板、真实双人联机进服

详见 `docs/验收记录.md`。

## 许可证

MIT，见 `LICENSE`。
