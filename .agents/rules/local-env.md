---
trigger: model_decision
description: 记录当前 Windows 11 开发机专属的 Java 与 Maven 绝对路径及标准 PowerShell 调用方式，禁止修改项目 Java 17 约定或写入公共配置。
---

# 本地开发环境与工具路径（仅当前开发机）

> **隔离声明**：本文件仅记录当前开发机的专属绝对路径，严禁修改 `backend/pom.xml` 的 Java 17 编译目标或影响其他组员的开发环境。

## 1. 已验证的本地环境

- **操作系统**：Windows 11 x64
- **默认终端**：PowerShell（默认编码 UTF-8）
- **Java 版本**：Oracle JDK 19.0.2
- **JDK 安装目录**：`C:\Program Files\Java\jdk-19`
- **Java 可执行文件**：`C:\Program Files\Java\jdk-19\bin\java.exe`
- **Java 编译器**：`C:\Program Files\Java\jdk-19\bin\javac.exe`
- **Maven 版本**：Apache Maven 3.9.11
- **Maven 安装目录**：`D:\Program Files\IntelliJ IDEA\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3`
- **Maven 可执行文件**：`D:\Program Files\IntelliJ IDEA\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn.cmd`
- **Maven 运行时 JDK**：JDK 19.0.2
- **环境变量**：`MAVEN_HOME`、`M2_HOME` 均未配置，Maven 未加入全局 `PATH`

## 2. 标准 PowerShell 调用方式

后续直接使用上述绝对路径，禁止重复进行 Java / Maven 安装位置的全盘搜索：

```powershell
# 版本检查
& "D:\Program Files\IntelliJ IDEA\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn.cmd" -v

# 编译（在 backend/ 下执行，离线缓存于默认 ~/.m2/repository）
& "D:\Program Files\IntelliJ IDEA\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn.cmd" -o clean compile

# 全量测试（在 backend/ 下执行）
& "D:\Program Files\IntelliJ IDEA\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn.cmd" -o test

# 定向测试（在 backend/ 下执行）
& "D:\Program Files\IntelliJ IDEA\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn.cmd" -o "-Dtest=<TestClass1,TestClass2>" test
```

> 说明：在终端沙盒下直接执行 `mvn.cmd` 会因读取用户目录 `~/.m2/settings.xml` 触发权限拒绝；仅需对 `mvn.cmd` 命令本身启用 `BypassSandbox: true`，不要将无关准备/检查命令混入同一越权命令中。

## 3. Java 17 项目契约与 JDK 19 兼容性

- `backend/pom.xml` 约定 `<java.version>17</java.version>`（由 `spring-boot-starter-parent:3.3.4` 传递为 `javac --release 17`）。
- 严禁为了适配本机 JDK 19 擅自修改 `backend/pom.xml` 中的 Java 版本、编译目标或公共依赖。
- 本机 Oracle JDK 19.0.2 通过 `--release 17` 可正常编译和运行 DHU-Fix 后端及全量 H2 测试套件。
