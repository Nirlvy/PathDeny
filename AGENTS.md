# PathDeny

- 接手先读 [项目总览](STATUS.md) 和 [任务台账](docs/tasks.md)。
- 挂接回调只读内存。禁止创建、防删、手动清理相互独立。保留固定白名单、旧规则格式兼容、选择器半选和返回位置。
- 运行 `./test.sh` 和 `./build.sh --ci 1` 检查逻辑与未签名构建。将 `ROBO_LIB` 指向 Robolectric 4.14.1 及 API 35 离线依赖后运行 `./android-tests.sh` 检查界面和挂接。删除测试仅使用临时目录。
