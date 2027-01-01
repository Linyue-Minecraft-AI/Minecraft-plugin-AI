# Minecraft-plugin-AI

自然语言生成 Minecraft Paper 插件项目，并在受限 Docker 容器中编译 JAR。

## 当前支持范围

- Paper API `1.21.4`，Java 21
- OpenAI-compatible Chat Completions API
- 生成 Java 源码、`plugin.yml`、固定的 Maven 项目配置和项目元数据
- Docker 构建，成功后可通过页面下载 `plugin.jar`

旧版 Minecraft、多版本矩阵、Spigot 和其他服务端目前不在支持范围内。

## 环境要求

- Java 21 或更新版本
- Maven 3.9+
- Docker Engine，且运行应用的用户可以访问 Docker daemon
- OpenAI-compatible 服务的 API key

## 配置与启动

Linux/macOS 示例：

```sh
export OPENAI_API_KEY="your-api-key"
# 可选：兼容服务的 OpenAI API 根地址和模型名
export OPENAI_BASE_URL="https://api.openai.com/v1"
export OPENAI_MODEL="gpt-4o-mini"
mvn spring-boot:run
```

然后打开 `http://localhost:8080/`。在 VS Code 中可用命令面板运行
**Simple Browser: Show**，再输入该地址。

也可以用环境变量调整配置：

| 变量 | 默认值 | 用途 |
| --- | --- | --- |
| `OPENAI_API_KEY` | 空 | 模型 API key；未设置时生成接口返回明确配置错误 |
| `OPENAI_BASE_URL` | `https://api.openai.com/v1` | OpenAI-compatible API 根地址 |
| `OPENAI_MODEL` | `gpt-4o-mini` | 模型标识 |
| `BUILD_DOCKER_IMAGE` | `maven:3.9.9-eclipse-temurin-21` | Maven 构建镜像 |
| `BUILD_TIMEOUT_SECONDS` | `180` | 单次构建超时，允许 1–900 秒 |
| `PROJECT_ROOT` | `data/projects` | 项目文件存储目录 |

不要把 API key 写入源码、前端或提交到 Git。

## 构建隔离

构建使用服务器生成的固定 `pom.xml`，不会执行模型返回的 Maven 配置。
Docker 容器有只读根文件系统、1 GiB 内存、2 CPU、128 个进程和超时限制，
并禁用 Java annotation processing。容器使用 bridge 网络，以便 Maven 下载
Paper API 与构建依赖。构建仅编译和打包插件，不会在构建时启动生成的插件。

模型生成的代码仍应在安装到真实服务器前由管理员审核。Docker 构建隔离不能
替代对最终 JAR 的代码审查，也不应把不可信插件直接安装到生产服务器。

## API

- `GET /api/status`：读取 AI 是否配置及支持的 Paper 版本
- `POST /api/generate`：生成插件项目
- `GET /api/projects`：按最近创建顺序列出已保存项目及构建状态
- `GET /api/projects/{id}/files`：读取项目文件
- `POST /api/build`：在 Docker 中编译项目
- `GET /api/projects/{id}/artifacts/plugin.jar`：下载构建产物