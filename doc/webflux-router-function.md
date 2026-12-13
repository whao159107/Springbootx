# 用 WebFlux 函数式端点实现「查询所有用户」

> 对应课程：第一个 Spring Boot 应用（二）
> 涉及文件：`pom.xml`、`UserRepository.java`、`RouterFunctionConfiguration.java`
> 文档日期：2026-12-14

---

## 1. 目标

在已有 `POST /person/save`（Spring MVC 注解式接口）的基础上，新增一个查询接口：

| 项目 | 内容 |
| --- | --- |
| 请求方法 | `GET` |
| 请求路径 | `/person/find/all` |
| 实现方式 | WebFlux 函数式端点（`RouterFunction`） |
| 响应类型 | `application/json` |
| 响应体 | 所有用户组成的 JSON 数组 |

本项目刻意同时演示两种编程模型：

- **注解式（Spring MVC 风格）**：`@RestController` + `@PostMapping`，保存用户；
- **函数式（WebFlux）**：`RouterFunction` + `HandlerFunction`，查询所有用户。

> 注：切换到 WebFlux 后，`@RestController` / `@PostMapping` 这类注解依然可用，由 WebFlux 的注解式控制器支持，因此 `POST /person/save` 不需要改动。

---

## 2. 改动清单

| 文件 | 改动 |
| --- | --- |
| `pom.xml` | 用 `spring-boot-starter-webflux` 替换 `spring-boot-starter-web` |
| `UserRepository.java` | 新增 `findAll()` 方法 |
| `config/RouterFunctionConfiguration.java` | 新增路由配置类（新建） |

---

## 3. 依赖调整

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-webflux</artifactId>
</dependency>
```

### 为什么不能两个 starter 都留着？

Spring Boot 在启动时根据 classpath 推断 Web 应用类型：

- 只有 WebFlux 相关类 → **REACTIVE**（Netty，启用 `RouterFunction`）
- 同时存在 Spring MVC 的 `DispatcherServlet` → **SERVLET**（Tomcat，忽略 `RouterFunction` 类型的 Bean）

因此如果同时保留 `spring-boot-starter-web` 和 `spring-boot-starter-webflux`，应用仍会按 Servlet 模式启动，`/person/find/all` 会返回 **404**。实际验证中，测试上下文类名为 `ReactiveWebMergedContextConfiguration`，说明应用已按 WebFlux 启动。

> `spring-boot-starter-thymeleaf` 对 Spring MVC / WebFlux 都支持，且其传递依赖 scope 为 `provided`，不会把 `spring-webmvc` 带进 classpath，可以继续保留。

---

## 4. 仓储新增查询方法

文件：`src/main/java/com/imooc/firstappdemo/repository/UserRepository.java`

```java
/**
 * 查询所有的用户对象
 *
 * @return 所有用户对象的集合（{@link ConcurrentHashMap} 的弱一致视图）
 */
public Collection<User> findAll() {
    return repository.values();
}
```

- `ConcurrentHashMap.values()` 返回的是**弱一致视图**：迭代期间允许并发写，不会抛 `ConcurrentModificationException`。
- 演示项目直接返回视图即可；生产环境如果需要稳定快照，可改为 `new ArrayList<>(repository.values())`。

---

## 5. 路由配置

文件：`src/main/java/com/imooc/firstappdemo/config/RouterFunctionConfiguration.java`

```java
package com.imooc.firstappdemo.config;

import com.imooc.firstappdemo.domain.User;
import com.imooc.firstappdemo.repository.UserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.server.RequestPredicates;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Flux;

import java.util.Collection;

@Configuration
public class RouterFunctionConfiguration {

    @Bean
    public RouterFunction<ServerResponse> personFindAll(UserRepository userRepository) {
        return RouterFunctions.route(
                RequestPredicates.GET("/person/find/all"),
                request -> {
                    // 返回所有的用户对象
                    Collection<User> users = userRepository.findAll();
                    Flux<User> userFlux = Flux.fromIterable(users);
                    return ServerResponse.ok().body(userFlux, User.class);
                });
    }
}
```

要点说明：

| 代码 | 作用 |
| --- | --- |
| `@Bean` 方法返回 `RouterFunction<ServerResponse>` | 把路由注册到 Spring 容器，WebFlux 自动发现并映射请求 |
| `RouterFunctions.route(predicate, handler)` | 把「请求匹配条件」和「处理函数」组合成一条路由 |
| `RequestPredicates.GET("/person/find/all")` | 只匹配 GET 方法且路径为 `/person/find/all` 的请求 |
| `request -> { ... }` | `HandlerFunction<ServerResponse>`，每个请求调用一次 |
| `Flux.fromIterable(users)` | 把集合转成响应式流，由 WebFlux 逐条序列化为 JSON |
| `ServerResponse.ok().body(userFlux, User.class)` | 200 OK，响应体为 `User` 类型的流，返回 `Mono<ServerResponse>` |

两个容易踩的坑：

1. **必须 `return` 路由结果**。如果写成 `RouterFunctions.route(...);` 而没有 `return`，方法声明了返回类型却没有返回值，会直接编译报错。
2. `@Bean` 方法的参数由 Spring 自动注入，**不需要**（也不建议）在参数或方法上加 `@Autowired`。

---

## 6. 接口说明

### 6.1 查询所有用户

```
GET http://localhost:8080/person/find/all
```

浏览器地址栏直接访问即可（GET 请求）。

响应示例：

```json
[
  {"id": 1, "name": "张三"},
  {"id": 2, "name": "李四"}
]
```

没有数据时返回 `[]`。

### 6.2 保存用户（补充说明）

原有接口不变：

```
POST http://localhost:8080/person/save?name=张三
```

⚠️ **`name` 必须放在查询参数里。** WebFlux 官方文档明确说明：

> The Servlet API “request parameter” concept conflates query parameters, form data, and multiparts into one. However, in WebFlux, each is accessed individually through `ServerWebExchange`. While `@RequestParam` binds to query parameters only, ...

也就是说，WebFlux 下 `@RequestParam` 只绑定**查询参数**，不会读取 `application/x-www-form-urlencoded` 表单体。用 `curl -d "name=张三"` 调用会返回：

```json
{"status": 400, "error": "Bad Request", "message": "Required String parameter 'name' is not present"}
```

如果确实要提交表单数据，应改用命令对象（data binding）或 `ServerRequest.formData()`。

---

## 7. 调试步骤

1. 在 `RouterFunctionConfiguration` 的下面这一行打断点：

   ```java
   Collection<User> users = userRepository.findAll();
   ```

   > 断点必须打在 **lambda 内部**。如果打在方法签名或 `return RouterFunctions.route(...)` 那一行，只会在**应用启动、创建 Bean 时**停一次，之后的请求不会再停。

2. 启动 Debug（`FirstAppDemoApplication` 的 `main` 方法）。

3. 先造数据：

   ```bash
   curl -X POST "http://localhost:8080/person/save?name=张三"
   curl -X POST "http://localhost:8080/person/save?name=李四"
   ```

4. 浏览器访问 `http://localhost:8080/person/find/all`，断点命中。

5. 在 Debugger 中可以观察：
   - `users`：仓储中的全部用户；
   - `userFlux`：包装后的响应式流；
   - 按 F8 单步、F9 放行，浏览器最终显示 JSON 数组。

---

## 8. 实测记录

| 检查项 | 结果 |
| --- | --- |
| `mvn -DskipTests compile` | 通过 |
| `mvn test` | 通过；测试上下文为 `ReactiveWebMergedContextConfiguration`（WebFlux 生效） |
| `GET /` | `200`，返回 `index.html` |
| `POST /person/save?name=test` | `200`，返回 `{"id":1,"name":"test"}` |
| `GET /person/find/all` | `200`，返回 `[{"id":1,"name":"test"}, ...]` |
| `POST /person/save` + 表单体 | `400`，提示缺少 `name` 参数（符合 WebFlux 的绑定规则） |

---

## 9. 常见问题

| 现象 | 可能原因 | 处理 |
| --- | --- | --- |
| `GET /person/find/all` 返回 404 | 没有引入 WebFlux；或同时存在 `starter-web` 导致按 Servlet 启动；或改了代码没重启 | 只保留 `starter-webflux`，重新编译并重启应用 |
| 保存用户返回 400，提示缺少 `name` | 用表单体传参（`-d` / Postman form-data） | 改用查询参数 `?name=xxx` |
| 编译报错 “Missing return statement” | `RouterFunctions.route(...)` 前漏写 `return` | 补上 `return` |
| 编译报错 “Cannot resolve method findAll()” | 仓储里没有 `findAll()` | 按第 4 节补充方法 |
| 断点不命中 | 断点打在了启动时执行的行（方法签名 / 路由构建） | 把断点移到 lambda 内的 `findAll()` 行 |
| 启动日志提示 `Cannot find template location: classpath:/templates/` | 配置了 Thymeleaf 但没有 `templates/` 目录 | 可忽略，或设置 `spring.thymeleaf.check-template-location=false` |
| 端口 8080 被占用 | 旧的调试进程没有停止 | 停止旧进程后重新启动 |

---

## 10. 关键类速查

| 类 / 注解 | 说明 |
| --- | --- |
| `@Configuration` | 配置类，内部 `@Bean` 方法向容器注册组件 |
| `RouterFunction<T>` | 路由函数：请求匹配条件 + 处理函数的组合 |
| `RouterFunctions.route(...)` | 构建 `RouterFunction` 的静态工厂方法 |
| `RequestPredicates.GET(path)` | 只匹配指定路径的 GET 请求 |
| `HandlerFunction<ServerResponse>` | 处理函数，输入 `ServerRequest`，输出 `Mono<ServerResponse>` |
| `ServerResponse` | 响应式响应构建器，`ok()` 表示 200 |
| `Flux<T>` | 0..N 个元素的响应式流 |
| `Mono<T>` | 0..1 个元素的响应式流 |
