# PathDeny

- 接手先读 [项目总览](STATUS.md) 和 [任务台账](docs/tasks.md)。
- 挂接回调只读内存。禁止创建、防删、手动清理相互独立。保留固定白名单、旧规则格式兼容、选择器半选和返回位置。
- 使用 JDK 21 和 Android SDK 35。运行 `./test.sh`、`./android-tests.sh`、`./build.sh --ci 1` 检查逻辑、挂接、界面和未签名构建。Android 测试按锁文件获取并核对依赖，可设置 `ROBO_LIB` 使用离线目录。删除测试仅使用临时目录。
