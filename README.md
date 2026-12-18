# 易办公（nav）

公司内网的办公导航与资料库：前后端一体的单体应用，单 jar 部署，达梦 DM8 存储，前端原生 JS 免构建。

## 功能

- **办公导航**：卡片式常用系统入口，分类管理、搜索、点击跳转
- **项目收纳**：项目列表（搜索 + 分页）；项目详情含项目信息、补充信息、文档（上传 / 下载 / 预览 / 分类 / 备注）
- **对接人登记**：快速登记 / 快速查询项目第三方对接人
- **公共信息**：公告 / 运维 / 基础设施等在线文档，富文本编辑（wangEditor 5，可粘贴图片），公告置顶醒目
- **知识分享记录**：分享会记录（正文 + 文档 + 图片 + 点赞 + 下载计数）
- **后台**：操作记录（审计）、回收站
- **账号**：注册 / 登录 / 忘记密码；登录后顶部可切换「预览模式 / 编辑模式」，所有登录用户都能维护内容

## 技术栈

| | |
|---|---|
| 后端 | Spring Boot 2.7.7，JDK 8 |
| 数据库 | **达梦 DM8**（必须，见下方「数据库」） |
| 前端 | 原生 JS + CSS，无构建；wangEditor 5、marked 离线内置 |
| 构建 | Maven |

## 快速开始

### 环境要求

- JDK 8+
- Maven 3.6+
- **达梦 DM8 数据库**（默认端口 5236）

### 1. 配置（必填）

```bash
cp config/application.yml.example config/application.yml
```

编辑 `config/application.yml`，**必填**项：

| 配置项 | 必填 | 说明 |
|---|---|---|
| `spring.datasource.url` | ✅ | `jdbc:dm://数据库IP:5236?socketTimeout=60000&connectTimeout=10000`（端口后不要加 `/nav`，那是库名不是模式） |
| `spring.datasource.username` | ✅ | 达梦用户，如 `SYSDBA`（需要建模式 / 建表权限） |
| `spring.datasource.password` | ✅ | 达梦口令；也可用环境变量 `SPRING_DATASOURCE_PASSWORD` 覆盖（优先级更高） |
| `server.port` | 否 | 默认 `8080` |
| `spring.datasource.schema` | 否 | 表所在模式（达梦 schema），默认 `NAV`，启动时不存在会自动创建；留空 = 不切模式 |
| `nav.files.dir` | 否 | 附件存放目录，默认 `./files` |

### 2. 启动

```bash
mvn -DskipTests package
java -jar target/nav-1.0.jar
```

或在 IDEA 里直接运行 `com.jingyuan.nav.NavApplication`。

首次启动会自动完成，无需手工建库建表：

1. 创建 `NAV` 模式（schema），已存在则忽略
2. 在 `NAV` 模式下建齐 15 张 `NAV_` 开头的表
3. 插入默认分类和一条示例公告

启动日志里会看到 `建表成功: NAV_xxx` / `NAV_ 表初始化完成`。

### 3. 使用

浏览器打开 `http://localhost:8080/` → 点「注册」创建账号 → 登录。

## 数据库

### 必须使用达梦 DM8

本项目 SQL 按达梦 DM8 编写，用到以下达梦 / Oracle 风格语法：

- `IDENTITY(1,1)` 自增主键
- `ROWNUM` 分页（后台操作记录）
- `CLOB` 大字段（富文本正文）
- `ALTER TABLE ... MODIFY ...`、`RENAME COLUMN`
- `CREATE SCHEMA NAV AUTHORIZATION <用户>`（启动时自动执行，模式名取自 `spring.datasource.schema`）

### 支持 MySQL 吗？

**不支持**，也没有在 MySQL 上验证过。如果一定要改 MySQL，需要动这些地方（供参考）：

| 位置 | 需要改什么 |
|---|---|
| `pom.xml` | 达梦驱动 `DmJdbcDriver8` 换成 `mysql-connector-java` |
| `config/application.yml` | `url` 改 `jdbc:mysql://IP:3306/nav?...`，`driver-class-name` 改 `com.mysql.cj.jdbc.Driver`，`spring.datasource.schema` 留空（MySQL 建库用 `CREATE DATABASE nav`） |
| `config/DataSourceConfig.java` | 跳过 `CREATE SCHEMA` 与 `setSchema` |
| `config/SchemaInitializer.java` | `IDENTITY(1,1)` → `AUTO_INCREMENT`；`CLOB` → `LONGTEXT`；`ALTER TABLE ... MODIFY CONTENT CLOB` → `MODIFY CONTENT LONGTEXT` |
| `dao/NavDao.listAuditPage` | `ROWNUM` 嵌套分页 → `LIMIT ?,?` |
| 表名大小写 | SQL 里表名都是大写；Linux 上的 MySQL 默认区分大小写，需要 `lower_case_table_names=1` 或把表名统一改小写 |

## 目录结构

```
nav/
├── pom.xml
├── config/application.yml.example   # 外部配置模板
├── deploy/                          # 服务器部署脚本（start.sh / stop.sh / nav.service）
└── src/main/
    ├── java/com/jingyuan/nav/
    │   ├── NavApplication.java
    │   ├── config/                  # 数据源（自动建 schema）、建表、登录拦截、MVC
    │   ├── controller/              # REST 接口
    │   ├── dao/                     # JdbcTemplate 数据访问
    │   ├── model/                   # 实体
    │   └── service/                 # 文件存储
    └── resources/
        ├── application.yml          # 本地配置（此文件不入库，用上面的模板）
        └── static/                  # index.html / app.js / projects.js / misc.js /
                                     # knowledge.js / admin.js / style.css / wangeditor/
```

## 数据表（全部在 `spring.datasource.schema` 指定的模式下，`NAV_` 前缀）

| 表 | 用途 |
|---|---|
| `NAV_CATEGORY` / `NAV_ITEM` / `NAV_AUDIT` | 导航分类、导航链接、操作记录 |
| `NAV_PROJECT` / `NAV_PROJECT_NOTE` / `NAV_PROJECT_DOC` / `NAV_DOC_CATEGORY` | 项目、补充信息、文档元数据、文档分类 |
| `NAV_CONTACT` | 项目第三方对接人 |
| `NAV_MISC` / `NAV_MISC_CATEGORY` / `NAV_MISC_IMG` | 公共信息、公共信息分类、正文图片 |
| `NAV_KNOWLEDGE` / `NAV_KNOWLEDGE_DOC` / `NAV_KNOWLEDGE_IMG` | 知识分享记录、附件、图片 |
| `NAV_USER` | 账号（用户名、姓名、密码） |

上传的文件本体不放数据库，存在 `nav.files.dir`（默认 `./files`）。

## 说明

- 删除均为软删除（进回收站可恢复），彻底删除需要二次确认
- 操作记录（审计）显示操作人姓名
- 会话存内存，重启服务后需重新登录
- 同一个 IP 连续输错密码 5 次会锁 60 秒
