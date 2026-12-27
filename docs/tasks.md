# PathDeny 任务与版本

## 当前任务

| 编号 | 状态 | 目标或结果 |
| --- | --- | --- |
| T1 | 已完成 · v0.5.0-r2 | 同目录的黑名单规则折叠成树。保留单项编辑、暂停、移除和切换名单后的展开状态。 |
| T2 | 已完成 · v0.5.0-r2 | 按用户确认的范围汇总全部启用规则，包括通配符。去掉逐项选择，永久删除仅确认一次，取消时保留文件。 |
| T3 | 已完成 · v0.5.0-r2 | 首页和「查看状态」只显示结果及下一步，保留主动自检和最近拦截。 |
| T4 | 已完成 · v0.5.0-r2 | 手动输入的黑名单允许在最后一级使用 `*`。用户确认 `/download/.*` 只指下载目录直属的隐藏项，也参与清理。 |
| T5 | 已完成 · v0.5.0-r1 | main 推送自动签名发布，其他分支仅构建。 |
| T6 | 待完善 · 真机验证 | 确认升级后 HyperOS 媒体存储已加载新规则，复核新建、移入和防删。 |
| T7 | 已失败 · 内核方案 | 旧版 BPF LSM 在目标设备的 inode 和 path 挂接都返回 524。用户选择 LSPosed，保留现有内核。 |

## 版本流水

### v0.5.0-r2

- 本版目标为 T1–T4。保留固定白名单、选择器的部分勾选和滚动位置、取消勾选只移除规则、隐藏桌面图标。
- 实际改动包括折叠相同目录、精简状态卡片、按父目录匹配通配规则。旧规则中的星号仍按字面处理。匹配到的目录连同内容进入清理预览，受保护或不可安全读取的目录跳过，执行前复核预览和规则。
- 目标结果为 T1、T2、T3、T4 均完成。T6 在真机复核。
- 验证与交付包括本地 741 项逻辑检查、15 项 Android 模拟测试以及未签名 APK 构建和对齐检查。首轮模拟测试在弹窗移除回调前读取了旧规则，调整为等待回调后通过。另用 10 万组随机名称与独立匹配实现交叉核对。[功能提交](https://github.com/Nirlvy/PathDeny/commit/fc2a9bd39b7de8684c8f6bf7aa0fba70427d8f6f) · [界面测试](../tests/android/RunUi.java) · [Actions](https://github.com/Nirlvy/PathDeny/actions/workflows/release.yml?query=branch%3Amain) · [签名包和校验值](https://github.com/Nirlvy/PathDeny/releases/tag/v0.5.0-r2)。

### v0.5.0-r1

- 本版目标为 T5，简化 README。
- 实际改动包括发布工作流、自动版本号和设置页版本显示。
- 目标结果为已完成。首次签名缺少密钥，配置发布环境后重新运行成功。
- 验证与交付包括本地 440 项逻辑检查、14 项 Android 模拟测试、[提交](https://github.com/Nirlvy/PathDeny/commit/6d1804fa607fc32e8fac643bcaa89fc094d6fc04)、[Actions](https://github.com/Nirlvy/PathDeny/actions/runs/50462278960) 和 [Release](https://github.com/Nirlvy/PathDeny/releases/tag/v0.5.0-r1)。已核对 APK 证书、校验值和模块入口。

## T6 真机复核

1. 覆盖安装后重启一次，打开「查看状态」并运行自检。检查规则已同步，记录五项操作的结果。
2. 在独立测试目录预先放入 `Download/PD-test/.cache/item`、`keep.pdf` 和 `sub/.keep`，再添加 `/download/PD-test/.*`。通过普通文件管理器验证直属的 `.new` 无法新建或移入，普通文件可创建。
3. 在只有测试规则的环境里清理。预览应只包含 `.cache` 和 `.cache/item`。取消后文件应保留，再次清理并确认后只删除预览项，规则仍在。将测试文件列入白名单后再验证防删。
