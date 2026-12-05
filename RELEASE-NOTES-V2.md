# Release Notes — V2.0.0

> **版本**: 2.0.0-SNAPSHOT
> **分支**: `V2`
> **发布日期**: 2026-12-05
> **上一版本**: V1.0 (`bf35e4c`)
> **Java**: 17+ (编译目标 17,推荐 JDK 21)
> **Spring Boot**: 3.2.5

---

## 一、版本概述

V2 是一次**架构重构**版本。核心变化:项目从单模块拆分为 **多模块 (multi-module)** 结构,
把「通用工具能力」与「业务应用」彻底分离,使工具包可以被其它项目直接复用。

| | V1.0 | V2.0.0 |
| --- | --- | --- |
| 模块数 | 1 (单体) | **2** (common + app) |
| 打包产物 | 单个 fat jar | common 普通 jar + app 可执行 fat jar |
| 工具包位置 | 与业务代码混在一起 | **独立模块,可独立发布/复用** |
| 包名根 | `com.example.template` | `com.example.template.common.*` / `com.example.template.app.*` |
| Maven 坐标 | `com.example:spring-boot-template` | `com.example:spring-boot-template-common` / `...-app` |

---

## 二、模块划分

```
spring-boot-template/                     ← 父 POM (packaging: pom)
│
├── spring-boot-template-common/          ← 公共工具模块 (jar,普通库)
│   └── com.example.template.common
│       ├── json/                        JSON 门面 (JsonHelper / TypeReference)
│       │   └── adapter/                 Jackson / Fastjson2 适配器
│       ├── http/                        HTTP 客户端 (Retrofit / OkHttp)
│       └── mybatis/                     MyBatis CRUD 增强层
│
└── spring-boot-template-app/             ← 应用模块 (jar,可执行 fat jar)
    └── com.example.template.app
        ├── Application.java             启动类
        ├── config/                      配置类
        ├── controller/                  REST 接口
        ├── service/                     业务逻辑
        ├── dto/                         传输对象
        ├── entity/                      实体
        ├── exception/                   异常处理
        └── mapper/                      MyBatis Mapper
```

### 依赖方向

```
spring-boot-template-app  ──────►  spring-boot-template-common
        (业务)                            (工具)
```

单向依赖,**不存在循环**。common 模块不依赖 app 模块,也不包含任何业务代码。

---

## 三、包名变更对照

V2 对所有包路径做了重新组织,便于一眼看出代码归属。

### 3.1 公共工具模块 (`spring-boot-template-common`)

| V1.0 包路径 | V2.0.0 包路径 | 说明 |
| --- | --- | --- |
| `com.example.template.util` | `com.example.template.common.json` | `JsonHelper` |
| `com.example.template.util.json` | `com.example.template.common.json.adapter` | JSON 适配器实现 |
| `com.example.template.common` (TypeReference) | `com.example.template.common.json` | `TypeReference` |
| `com.example.template.util` (FileHelper) | `com.example.template.common.file` | `FileHelper` |
| `com.example.template.client` | `com.example.template.common.http` | Retrofit 客户端 |
| `com.example.template.mybatis` | `com.example.template.common.mybatis` | MyBatis 增强层 |

### 3.2 应用模块 (`spring-boot-template-app`)

| V1.0 包路径 | V2.0.0 包路径 |
| --- | --- |
| `com.example.template` (Application) | `com.example.template.app` |
| `com.example.template.config` | `com.example.template.app.config` |
| `com.example.template.controller` | `com.example.template.app.controller` |
| `com.example.template.service` | `com.example.template.app.service` |
| `com.example.template.dto` | `com.example.template.app.dto` |
| `com.example.template.entity` | `com.example.template.app.entity` |
| `com.example.template.exception` | `com.example.template.app.exception` |
| `com.example.template.mapper` | `com.example.template.app.mapper` |

### 3.3 迁移脚本(批量替换)

```bash
# 在项目根目录执行
find . -name "*.java" -exec sed -i \
  -e 's/com\.example\.template\.util\.json/com.example.template.common.json.adapter/g' \
  -e 's/com\.example\.template\.util\.JsonHelper/com.example.template.common.json.JsonHelper/g' \
  -e 's/com\.example\.template\.util\.FileHelper/com.example.template.common.file.FileHelper/g' \
  -e 's/com\.example\.template\.util/com.example.template.common.json/g' \
  -e 's/com\.example\.template\.client/com.example.template.common.http/g' \
  -e 's/com\.example\.template\.mybatis/com.example.template.common.mybatis/g' \
  -e 's/com\.example\.template\.\(config\|controller\|service\|dto\|entity\|exception\|mapper\)/com.example.template.app.\1/g' \
  {} +
```

---

## 四、新增功能

### 4.1 公共工具模块 (`spring-boot-template-common`)

一个**零业务依赖**的工具包,可直接 `mvn install` 后在其它项目中引用。

#### 4.1.1 JSON 门面 (`common.json`)

- `JsonHelper` — SLF4J 风格的 JSON 门面,业务代码不直接依赖 Jackson/Fastjson2
- `JsonHelper.toList(String, Class<T>)` — JSON 数组 → 类型化列表,免写 `TypeReference` 模板代码
- `TypeReference` — 项目级泛型捕获,屏蔽底层 JSON 库差异
- `adapter/` — `JsonAdapter` SPI + `JacksonJsonAdapter` + `Fastjson2JsonAdapter`
- 运行时切换实现:`JsonHelper.setAdapter(...)` / `setAdapterByName(...)`

#### 4.1.2 HTTP 客户端 (`common.http`)

- `@RetrofitClient(clientName = "...")` — 标记客户端接口
- `@EnableRetrofitClients("包路径")` — **MyBatis 风格自动扫描注册**,新增客户端零注册代码
- `RetrofitClientRegistrar` — `ImportBeanDefinitionRegistrar` 实现
- `RetrofitClientFactoryBean` — `FactoryBean` 实现,负责构建 Retrofit 代理
- `ClientProperties` — host + 超时 + 日志开关统一配置(全部在 `clients.<name>.*` 下)
- `OkHttpHelper` — 即席请求封装,与 Retrofit 共用同一套配置
- `JsonHelperConverterFactory` — Retrofit 的 JSON 转换器,内部走 `JsonHelper`

#### 4.1.3 MyBatis 增强层 (`common.mybatis`)

**9 个实体注解:**

| 注解 | 作用 |
| --- | --- |
| `@Table("users")` | 绑定表名(必需) |
| `@Column("col")` | 覆盖列名(默认驼峰转下划线) |
| `@Id` | 主键字段(必需) |
| `@Ignore` | 在 CRUD SQL 中跳过该字段 |
| `@LogicDelete` | 软删除列(0 有效 / 1 已删) |
| `@CreatedAt` | 创建时间戳 |
| `@UpdatedAt` | 最后更新时间戳 |
| `@CreatedBy` | 创建者标识 |
| `@UpdatedBy` | 最后修改者标识 |

**两种 CRUD 风格(共用同一套元数据 / 审计 / SQL 管线):**

| 风格 | 类 | 适用场景 |
| --- | --- | --- |
| 接口式 | `BaseMapper<T>` | 每个实体一个 `@Mapper` 接口,支持自定义 SQL |
| 编程式 | `SingleEntityMapper<T>` | 不写接口、不写 XML,直接注入 Spring Bean |

**支撑类:** `EntityMeta`(实体级元数据缓存)、`EntityField`(字段级元数据缓存)、
`SqlProvider`(SQL 构建)、`MapperBridge`(`@XxxProvider` 抽象方法)、
`AuditorProvider`(可插拔的时间 / 当前用户提供者)。

**自动语义:**
- SELECT 自动过滤软删除行
- `deleteById` 自动转成 UPDATE 翻转软删除标志;`hardDeleteById` 真删除
- INSERT / UPDATE 自动填充审计字段
- `count()` 只统计未软删行

#### 4.1.4 文件工具 (`common.file`)

- `FileHelper` — 统一的文件读写 / 新建 / 复制 / 移动 / 删除封装
- 默认 UTF-8 编码,`IOException` 包装为非受检的 `FileHelperException`

### 4.2 应用模块 (`spring-boot-template-app`)

- `Application` — 启动类,含 `@EnableRetrofitClients("com.example.template.common.http")`
- `config/` — `JsonConfig`(绑定 `json.implementation`)、`MyBatisConfig`、
  `ApolloConfig`、`SingleEntityMapperConfig`(声明 `SingleEntityMapper` Bean)
- `controller/` — `UserController`、`DemoController`
- `service/` — `UserService` / `UserServiceImpl`
- `entity/` — `User`(已加全部 9 个注解)
- `mapper/` — `UserMapper extends BaseMapper<User>` + 自定义查询 `findByEmailLike`
- `exception/` — `NotFoundException` + `GlobalExceptionHandler`
- `dto/` — `ApiResponse`、`UserDto`

---

## 五、构建与配置变更

### 5.1 父 POM 新增

- `packaging` 改为 `pom`,声明 `<modules>`
- 新增 `<dependencyManagement>` 统一管理两个内部模块与全部第三方版本
- Lombok 提升到父 POM 的 `<dependencies>`(继承给所有模块),
  **解决多模块下注解处理器不被自动加载的问题**

### 5.2 common 模块

- `spring-boot-maven-plugin` 设置 `<skip>true</skip>` —— 库模块**不产出**可执行 fat jar

### 5.3 app 模块

- 依赖 `spring-boot-template-common`
- `spring-boot-maven-plugin` 保留 `repackage` —— 产出可执行 fat jar
- `finalName` 固定为 `spring-boot-template-app`

### 5.4 构建产物

```bash
mvn clean package
```

| 产物 | 路径 |
| --- | --- |
| 父 POM | `target/` (无产物,pom packaging) |
| 公共工具库 | `spring-boot-template-common/target/spring-boot-template-common-2.0.0-SNAPSHOT.jar` |
| 应用可执行包 | `spring-boot-template-app/target/spring-boot-template-app.jar` |

启动:

```bash
java -jar spring-boot-template-app/target/spring-boot-template-app.jar
```

### 5.5 新增 `build.sh` 构建脚本

项目根目录新增 `build.sh`,自动定位并使用 **JDK 21**(多模块下 Lombok 的
注解处理器必须配合 JDK 21 才能正常加载):

```bash
./build.sh              # clean install + 全部测试
./build.sh package      # clean package (跳过测试)
./build.sh test         # 只跑测试
./build.sh run          # 用 dev 配置运行应用
```

JDK 查找顺序:`JAVA_HOME_21` → `~/.local/opt/jdk21` → `~/dev_tools/jdks/openjdk-21`
→ `/usr/lib/jvm/*` → 自动扫描版本号匹配 21 的 JDK。找不到时报错退出,不静默降级。

---

## 六、测试重构

### 6.1 测试分布调整

| 测试类 | V1.0 位置 | V2.0.0 位置 | 数量 |
| --- | --- | --- | --- |
| `JsonHelperTest` | app | **common** | 14 |
| `FileHelperTest` | app | **common** | 9 |
| `RetrofitClientFactoryBeanTest` | app | **common** | 2 |
| `RetrofitClientRegistrarTest` | app | **common** | 3 |
| `AutoRegistrationEndToEndTest` | app | **common** | 1 |
| `UserServiceImplTest` | app | app | 5 |
| `UserControllerTest` | app | app | 6 |
| `ApplicationTest` | app | app | 1 |
| `BaseMapperIntegrationTest` | app | app | 8 |
| `SingleEntityMapperIntegrationTest` | app | app | 8 |

**合计 57 个测试,全部通过。**

### 6.2 解耦处理

原 `JsonHelperTest` 依赖 app 模块的 `UserDto`,`RetrofitClientFactoryBeanTest` 依赖
`ApiResponse` —— 这会造成 common → app 的循环依赖。V2 在 common 模块内新增
测试专用 DTO 解决:

- `common.json.TestUserDto`
- `common.http.TestApiResponse`

同时新增 `common/src/test/resources/common-test.yml`,替代原先依赖 app 模块
`application.yml` 的 `FileHelperTest` 断言。

### 6.3 MyBatis 集成测试的位置

`BaseMapperIntegrationTest` 与 `SingleEntityMapperIntegrationTest` 依赖 app 模块的
`User` 实体与 `UserMapper`,因此**保留在 app 模块**(`app/src/test/.../mybatis/`),
而不是放在提供工具的 common 模块。

---

## 七、兼容性说明

### 7.1 破坏性变更 (Breaking Changes)

V2 是**破坏性版本**,从 V1 升级需要修改 import:

| 变更类型 | 影响 |
| --- | --- |
| 包路径重命名 | 所有引用工具类的文件需更新 import |
| Maven 坐标变更 | 依赖本项目的下游需改为 `spring-boot-template-common` / `-app` |
| 目录结构变更 | `src/main/java` 移到各模块下 |

**业务逻辑、API 行为、数据库表结构、配置项 key 均无变化。**

### 7.2 无变化的项

- 所有配置项 key 不变:`json.implementation`、`clients.*`、`spring.datasource`、`app.apollo.*`
- 数据库表结构不变(`users` 表 + 审计列 + `deleted` 列)
- HTTP 接口路径与返回结构不变
- `JsonHelper` / `FileHelper` / `BaseMapper` / `SingleEntityMapper` 的公开 API 不变

---

## 八、升级步骤

1. 从 `V2` 分支切出你的功能分支
2. 全局替换 import(见 §3.3 脚本)
3. 检查 MyBatis XML 的 `namespace` 与 `type` 属性是否已更新:
   ```xml
   <mapper namespace="com.example.template.app.mapper.UserMapper">
       <resultMap id="UserResultMap" type="com.example.template.app.entity.User">
   ```
4. 检查 `@MapperScan` / `@EnableRetrofitClients` 的包路径
5. 执行 `mvn clean package` 验证

> **注意**: 本地构建请使用 **JDK 21**。Spring Boot 3.2.5 管理的 Lombok 1.18.32
> 不支持 JDK 23+ 的 javac 内部 API,JDK 27 下会出现
> `TypeTag :: UNKNOWN` 编译错误。

---

## 九、已知问题与后续计划

### 9.1 已知问题

- Lombok 版本受 Spring Boot BOM 约束(JDK 21 可用,JDK 27 不可用)。
  后续可升级到 Spring Boot 3.3+ / Lombok 1.18.34+ 以支持新 JDK。

### 9.2 后续计划

| 方向 | 说明 |
| --- | --- |
| 工具包独立发布 | `spring-boot-template-common` 可单独发到内部 Maven 仓库 |
| 工具包自动配置 | 引入 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`,让工具开箱即用,无需 `@EnableRetrofitClients` |
| 更多工具 | 分布式锁、幂等、限流、Excel 导入导出、缓存封装 |
| 分页支持 | `BaseMapper` 增加 `Page<T> selectPage(...)` |
| 批量操作 | `insertBatch` / `updateBatch` / `deleteBatchByIds` |

---

## 十、版本历史

| 版本 | 分支 | 日期 | 说明 |
| --- | --- | --- | --- |
| **2.0.0** | `V2` | 2026-12-05 | 拆分为 common + app 双模块;包路径重组;测试按模块重新分布 |
| 1.0.0 | `V1.0` / `main` | 2026-10-09 | 单模块结构;新增 MyBatis 注解 CRUD 与 `SingleEntityMapper`;中英双 README |

---

## 十一、贡献者

- Austin (`austinlyway`) — 架构设计与实现
