# 乐易合同双月汇总

工作台沿用 mars-admin 登录、菜单、权限及操作日志。从“合同双月汇总”进入，或打开应用的 `/contract/bimonth`。一个工作页处理台账导入、分期排期、实际发生登记和双月导出。

## 日常使用

1. 选择“导入台账”，上传销售合同统计表并核对基准日。预览按“汇总表”的合同总计行取数。首次导入确认后，合同余额已经可见，月度计划栏留空。
2. 点击合同号或月份金额。选开票、付供应商或收客户款，整笔填写预计日期即可。分期时调整各期比例和日期；实际办理后可以按日期和金额分次登记。保存后预览会更新。
3. 选择报表首月，检查相邻两个月，再点“导出 Excel”。文件中只有“双月汇总表”一张工作表，保留 11 列。空白和明确的零分别显示，全部已实开的月份用绿色字体。已确认的质保回款可在“收客户款”里单独排一期。
4. 换新版台账时，先核对预览中的原余额、新余额和未执行排期。新台账已吸收旧版实绩时，核对后确认。旧批次可查看和导出；同一文件重复上传可直接打开已有批次。

## 本机启动

本次配置的工作台使用本机专用 MySQL 8 数据库和 Redis，默认入口为 [合同双月汇总](http://127.0.0.1:18091/contract/bimonth)。登录资料保存在当前 Windows 用户的 `%LOCALAPPDATA%\LeyiBimonth\登录信息.txt`。从项目根目录执行：

```powershell
.\scripts\Start-Bimonth.ps1
```

启动脚本从当前用户的本地配置读取连接信息。程序日志位于 `%LOCALAPPDATA%\LeyiBimonth` 下的 `app-*.log`。该目录也含本机专用 MySQL 数据文件和登录配置，备份数据库请使用 MySQL 备份工具。

## 在已有 mars-admin 上部署

使用 Java 17、Maven、Node.js 和 MySQL 8。先在目标 mars-admin 数据库执行仓库的 `sql/leyi-contract.sql`。脚本创建五张 `ly_` 业务表并登记菜单和按钮权限。已有数据库只需要这一份业务脚本。缺少 mars-admin 基础结构的新实例，先完成框架的初始化。

在仓库根目录构建。先打包网页到被 Git 忽略的 `mars-ui/dist`，再将它装入 Spring Boot JAR。

```powershell
Push-Location mars-ui
npm.cmd ci
npm.cmd run build -- --outDir dist --emptyOutDir
Pop-Location
$webBuild = (Resolve-Path 'mars-ui/dist').Path
mvn.cmd "-Dmars.ui.dir=$webBuild" package -pl mars-starter -am
```

产物为 `mars-starter/target/mars-starter-1.0.0.jar`。设置 `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME`、`SPRING_DATASOURCE_PASSWORD` 和对应的 `SPRING_DATA_REDIS_*` 环境变量，从已有环境启动该 JAR。角色管理中按需授予“合同双月汇总”菜单及导入、编辑、导出权限。

## 代码与数据

| 位置 | 内容 |
| --- | --- |
| `mars-core/mars-biz/src/main/java/com/mars/biz/contract` | 台账解析、金额计算、事务保存、HTTP 接口和 Excel 导出 |
| `mars-ui/src/views/contract/bimonth` | 月报页面、导入核对、排期与实际发生登记 |
| `mars-core/mars-biz/src/test/java/com/mars/biz/contract` | 余额、分期舍入、部分办理、跨年、重导吸收实际发生额和输入格式的回归测试 |
| `sql/leyi-contract.sql` | MySQL 表结构、权限与菜单 |

`ly_batch` 保存文件摘要和基准日，`ly_balance` 保存每个合同的余额和来源，`ly_plan` 与 `ly_actual` 保存分期和实际发生记录。最新可编辑批次及修订号记录在 `ly_state`。预览和导出使用同一计算服务，导出时校验预览修订号。金额按分计算，批次切换和排期保存使用事务。
