# GB/T 28181（2016 / 2022）自研信创国标视频平台

基于 **JDK 17 + Spring Boot 3.3 + JAIN-SIP + MyBatis-Plus + MySQL + Redis + ZLMediaKit + Vue 3 (Element Plus)** 自主研发的全栈国标视频联网平台，全面支持 **GB/T 28181-2016** 与 **GB/T 28181-2022** 双版本设备接入、实时预览、录像回放、PTZ 云台控制、告警推送、向上国标级联及 SM3 防篡改安全审计。

---

## 工程模块总览（v3.0 企业级安全架构版）

| 目录/模块 | 职责说明 |
| :--- | :--- |
| `gb-common` | 统一响应/异常、多租户上下文 `TenantContextHolder`、2011/2016/2022 枚举、MD5/SM3 摘要认证、国密 SM2 硬件指纹 License 信封与验签、PTZ 指令编码、UTF-8/GBK 自适应 XML |
| `gb-domain` | MyBatis-Plus SQL 级多租户自动隔离插件 (`TenantLineInnerInterceptor`)、全量业务实体与 Mapper（含 14 张租户隔离表及 `sys_config` 五域持久化配置表） |
| `gb-media` | ZLMediaKit REST 客户端（RTP收流、拉流代理、级联推流、云端MP4录制、抓拍）、SSRC 池、SM3 防盗链、WebHook 回调 |
| `gb-sip` | JAIN-SIP (UDP+TCP 5060) 双栈、2011/2016/2022 鉴权与免鉴权开关、下级平台自动识别与 `SUBSCRIBE Catalog`、录像检索与 `MANSRTSP` 回放、语音广播 `Broadcast`、向上级联目录分包推送与 `INVITE/BYE` 转发 |
| `gb-sdk` | 插件化多厂商 SPI 驱动框架（内置海康威视 ISAPI+RTSP、大华股份 CGI+RTSP、通用 RTSP，预留 Native JNA SDK 桥接点，支持 SDK 转国标网关） |
| `gb-license-tool` | **独立离线商业授权签发工具 CLI**（`keygen` / `issue` / `verify`，与服务端彻底物理隔离，私钥绝不进入服务端或 Docker 镜像） |
| `gb-server` | Spring Boot 3 主服务、Controller 级 `@RequirePermission` 三员分立强鉴权、SQL 级多租户配额拦截、五域持久化配置中心、云端录像、纯 Java VQD 诊断、OpenAPI、告警 WebSocket |
| `gb-web` | Vue 3 + TypeScript + Element Plus 企业控制台（15 大功能页：含五域配置中心、离线 `.lic` 导入中心、超管多租户视角切换器、嵌入式 `/embed/player`） |
| `sql/` | 全量脚本（MySQL 8 / 达梦 DM8 / 人大金仓 KingbaseES）+ 增量升级脚本（`upgrade_v1.1` / `upgrade_v1.2` / `upgrade_v2.0` / `upgrade_v3.0`） |
| `docs/` | [商业化差距与演进路线](docs/COMMERCIAL_ROADMAP.md) |

---

## 一键全栈容器化部署（推荐交付方式）

> 无需在宿主机安装 JDK 17、Maven 或 Node.js，仅需 Docker Compose 即可拉起全套 5 个服务。

### 1. 配置宿主机可达 IP
```bash
cp .env.example .env
# 编辑 .env，将 PUBLIC_IP 改为摄像头与浏览器可访问的宿主机局域网/公网 IP
```

### 2. 分层启动（基础环境与业务应用解耦）
```bash
# 第一步：启动基础环境 (MySQL / Redis / ZLMediaKit)，并自动创建共享网络 gb28181-net
docker compose -f docker-compose.infras.yml up -d

# 第二步：待 MySQL / Redis 就绪后，构建并启动应用服务 (gb-server / gb-web)
docker compose -f docker-compose.app.yml up -d --build
```
> 后续日常更新前后端代码时，只需单独执行 `docker compose -f docker-compose.app.yml up -d --build --force-recreate`，不影响底层数据库与流媒体服务。

### 3. 登录控制台并配置流媒体 IP
1. 浏览器访问：`http://<宿主机IP>`
2. 默认管理员账号：`admin` / `admin123`（首次启动自动采用 **SM3 + 随机盐** 写入数据库）
3. 进入左侧 **「活跃流与节点」** -> 编辑默认节点 `zlm-node-1`，将 **SDP 推流 IP** 与 **前端拉流 IP** 修改为宿主机实际 IP（确保摄像头能推流到 ZLM、浏览器能拉到流）。

---

## 本地前后端分离开发模式

1. 仅启动底层依赖：
   ```bash
   docker compose -f docker-compose.infras.yml up -d
   ```
   *(注：本地 IDE 启动后端时，将 `docker/zlm-config.ini` 中的 `gb-server` 改为 `host.docker.internal`，并将 `gb_media_server.api_ip` 设为 `127.0.0.1`)*
2. 启动后端（JDK 17 + Maven 3.8+）：
   ```bash
   mvn clean test
   mvn -pl gb-server spring-boot:run
   ```
3. 启动前端（Node 20+）：
   ```bash
   cd gb-web
   npm install
   npm run dev
   ```
   浏览器访问 `http://localhost:5173`。

---

## 摄像头（海康 / 大华 / 宇视）国标接入配置示例

在摄像头管理后台的 **「平台接入 -> GB/T 28181」** 中填写：
- **协议版本**：GB/T 28181-2016 或 GB/T 28181-2022
- **SIP 服务器 ID**：`34020000002000000001`（与 `.env` 中 `GB_SIP_SERVER_ID` 一致）
- **SIP 服务器域**：`3402000000`
- **SIP 服务器地址**：`<宿主机 PUBLIC_IP>`，端口 `5060`（UDP 或 TCP 均可）
- **注册密码**：`admin123`
- **接入 GB/T 28181-2022（SM3 摘要）设备**：
  可提前在控制台 **「设备与通道 -> 预配置接入设备」** 中录入设备编码并选择 `GB/T 28181-2022` + `国密 SM3`，或将 `.env` 中 `GB_SIP_AUTH_ALGO` 设为 `SM3`。

---

## 信创数据库平滑切换指引（达梦 DM8 / 人大金仓 KingbaseES）

1. 执行对应建表脚本：[sql/init_dm8.sql](sql/init_dm8.sql) 或 [sql/init_kingbase.sql](sql/init_kingbase.sql)；已有 MySQL v2.0 老库请执行 [sql/upgrade_v3.0_mysql.sql](sql/upgrade_v3.0_mysql.sql)。
2. 在 `gb-domain/pom.xml` 中添加对应国产 JDBC 驱动（如 `DmJdbcDriver18` / `kingbase8`）。
3. 修改 `application.yml` 中的 `spring.datasource.url` 与 `driver-class-name`，MyBatis-Plus 分页插件自动识别方言，**业务代码零修改**。

---

## v3.0 企业级安全架构核心特性

### 1. 独立离线商业授权工具 (`gb-license-tool`)
- **物理隔离**：`gb-license-tool` 独立打包，严禁随 `gb-server` 部署；Web 端仅支持上传/粘贴 `.lic` 文件导入，验签严格使用服务端环境变量 `GB_LICENSE_PUBLIC_KEY`（`gb.license.public-key`）固化的厂商 SM2 公钥。
```bash
# 打包离线签发工具
mvn -pl gb-license-tool -am package -DskipTests

# 1) 厂商一次性生成 SM2 密钥对（私钥离线保存，公钥配置到服务端 GB_LICENSE_PUBLIC_KEY）
java -jar gb-license-tool/target/gb-license-tool-1.0.0.jar keygen --out ./vendor-keys

# 2) 按客户机硬件指纹离线签发 .lic 授权文件
java -jar gb-license-tool/target/gb-license-tool-1.0.0.jar issue \
  --private-key ./vendor-keys/vendor-sm2.key \
  --customer "某省智慧政务视频联网中心" \
  --fingerprint "<客户机硬件指纹>" \
  --max-channels 2000 --max-streams 500 --days 365 \
  --out ./customer.lic

# 3) 离线验签自检
java -jar gb-license-tool/target/gb-license-tool-1.0.0.jar verify \
  --public-key ./vendor-keys/vendor-sm2.pub --license ./customer.lic
```

### 2. Controller 级 `@RequirePermission` 三员分立强鉴权
- `AuthAndAuditInterceptor` 强制拦截所有声明 `@RequirePermission` 的接口，越权立即返回 HTTP `403` 并写入带 SM3 完整性摘要的安全审计日志：
  - `SYS_ADMIN`（系统管理员）：设备/通道/录像/级联/流媒体及业务系统配置域（无权修改 `SECURITY_AUTH` 域与审计日志）
  - `SEC_ADMIN`（安全保密员）：租户/用户/角色权限分配及 `SECURITY_AUTH` 安全策略域
  - `AUDITOR`（安全审计员）：只读查阅全平台 SM3 安全审计日志
  - `OPERATOR`（值班操作员）：受角色细粒度开关（实时/回放/云台/下载）及 `CUSTOM_GROUPS` 目录树数据范围约束

### 3. SQL 级多租户隔离与配额熔断
- MyBatis-Plus `TenantLineInnerInterceptor` 自动对 14 张核心业务表注入 `tenant_id = ?` 条件；非 `ADMIN` 账号严格锁定本租户，超级管理员可在页面顶栏切换租户视角（自动透传 `X-Tenant-Id` 请求头）。
- 新增设备、并发拉流与用户登录均强制校验租户启用状态、到期时间及 `max_devices` / `max_streams` 配额。

### 4. 五域持久化配置中心 (`sys_config`)
- 将系统配置拆分为 **国标 SIP 信令 (`SIP_SIGNALING`) / 流媒体与分发 (`MEDIA_STREAM`) / 存储与录像策略 (`STORAGE_RECORD`) / 安全与等保策略 (`SECURITY_AUTH`) / 运维与告警通知 (`ALERT_NOTIFY`)** 五大域，启动自动加载、界面修改落库并实时热生效。
