<div align="center">

# HQX-admin

![Java](https://img.shields.io/badge/Java-17-orange?style=flat-square&logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2.2-green?style=flat-square&logo=springboot)
![MyBatis-Plus](https://img.shields.io/badge/MyBatis--Plus-3.5.5-blue?style=flat-square)
![Vue](https://img.shields.io/badge/Vue-3.4-brightgreen?style=flat-square&logo=vue.js)
![Naive UI](https://img.shields.io/badge/Naive%20UI-2.37-blue?style=flat-square)

**企业级后台管理系统与销售合同财务预测平台**

</div>

## 项目简介

`HQX-admin` 是基于 **Spring Boot 3 + MyBatis-Plus + Vue 3 + Naive UI** 构建的前后端分离企业管理后台，在完整 RBAC 权限体系、工作流、定时任务、站内信与系统监控的基础上，重点面向项目型销售合同场景提供了 **合同双月汇总**、**收付款预测** 与 **质保金到期跟踪提醒** 等核心业务能力。

---

## 核心功能模块

### 1. 合同双月汇总（`/contract/bimonth`）
- **台账导入与版本管理**：支持上传销售合同统计表（`.xlsx`），导入前提供余额变动与冲突预览，支持多批次历史版本切换与版本删除。
- **完整增删改闭环**：支持手动新增合同（无台账时自动建立手动台账版本）、编辑合同金额与未开票/应付/应收余额、删除合同及级联清理排期。
- **双月排期与实绩核销**：按开票、付供应商、收客户款三类事项拆分期数与比例，登记实际发生额并自动计算剩余未开票金额。
- **汇总表导出**：一键导出双月汇总 Excel 报表。

### 2. 合同收付款预测与质保金跟踪（`/contract/forecast`）
- **标准导入模板**：提供带下拉选项与自动公式校验的标准平铺 Excel 导入模板（支持分批/子项目、预付/到货/验收/质保四节点比例、账期与质保期配置）。
- **多子项目拆分与覆盖率校验**：支持单项目整体排期及多子项目/分批次独立拆分，自动按子项目分组校验节点比例是否配满 100%。
- **动态节点推算**：基于签订、到货、验收日期与账期/质保期参数，自动推算各节点应收/应付日期、质保金到期日及月度现金流预测。
- **质保金到期提醒**：定时扫描即将到期/已到期的质保金节点，通过「站内信 + 首页提醒」推送给对应经办角色，并支持去重与人工核销。

### 3. 基础平台能力
- **权限与组织**：用户、角色、菜单按钮权限（Sa-Token）、部门、岗位、字典与系统配置。
- **消息与任务**：站内信通知、公告、WebSocket 实时推送、Quartz 定时任务与操作日志。
- **扩展能力**：审批工作流（Warm-Flow）、文件存储（本地/MinIO/OSS）、代码生成与服务监控。

---

## 模块架构

```text
mars-admin
├── mars-common                # 通用常量、响应体、异常与工具类
├── mars-infra                 # 基础设施模块（DB / Redis / OSS / Mail / WebSocket / Crypto 等）
├── mars-core
│   ├── mars-system            # 系统管理与 RBAC 权限
│   ├── mars-auth              # 认证与授权
│   ├── mars-message           # 站内信、公告与消息推送
│   ├── mars-workflow          # 审批工作流
│   └── mars-biz               # 业务核心层（标准 MVC + MyBatis-Plus：entity / mapper / dto / service / support）
├── mars-job                   # 定时任务模块
├── mars-api
│   └── mars-admin-api         # 管理端 REST Controller 入口层
├── mars-starter               # Spring Boot 启动模块（内嵌打包后的前端静态资源）
├── mars-ui                    # Vue 3 + TypeScript + Vite + Naive UI 前端工程
└── sql                        # 数据库初始化脚本
```

---

## 技术栈

| 层级 | 主要技术 |
|------|----------|
| 后端 | Java 17、Spring Boot 3.2.2、MyBatis-Plus 3.5.5、Sa-Token 1.37.0、Quartz、Apache POI |
| 前端 | Vue 3.4、Vite 5、TypeScript 5.3、Naive UI 2.37、Pinia、Vue Router |
| 存储 | MySQL 8.0+、Redis 7.0+ |

---

## 快速开始

### 1. 初始化数据库
在 MySQL 8 中依次执行 `sql/` 目录下的初始化脚本（系统基础表 + `leyi-contract.sql` + `leyi-forecast.sql`），并在 `mars-starter/src/main/resources/application-dev.yml` 中配置数据库与 Redis 连接信息。

### 2. 前端构建（同步至后端静态资源）
```bash
cd mars-ui
npm install
npm run build
```

### 3. 后端编译与启动
```bash
mvn -pl mars-starter -am package -DskipTests
java -jar mars-starter/target/mars-starter-1.0.0.jar
```
