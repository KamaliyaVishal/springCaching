# Spring Boot In-Memory Caching — Concept Guide

This README explains the Spring Caching abstraction using the uploaded
`StudentServiceImpl.java` as a working example. It covers what each
annotation does, how keys are computed, how the cache interacts with the
database, and the gotchas visible in this specific implementation.

---

## 1. What Spring Caching Actually Is

Spring's caching support (`spring-context` + `spring-boot-starter-cache`)
is an **abstraction**, not a cache implementation. You annotate methods,
and Spring wraps them with a proxy that intercepts calls:

- **Cache hit** → the method body never runs; the stored value is returned.
- **Cache miss** → the method runs, and its return value is stored before
  being returned.

The actual storage engine (in-memory map, Caffeine, Redis, EhCache, etc.)
is pluggable via a `CacheManager`. This project uses Spring's default
**in-memory** `ConcurrentMapCacheManager` (no `spring.cache.type` override
and no external cache dependency configured), so all cached data lives in
JVM heap and is lost on restart.

### Enabling it
Caching is inactive until enabled, typically on the main application class:

```java
@SpringBootApplication
@EnableCaching
public class SpringCachingApplication { ... }
```

Without `@EnableCaching`, every `@Cacheable`, `@CachePut`, and
`@CacheEvict` annotation is silently ignored.

---

## 2. How the Proxy Mechanism Works

Spring caching is implemented via **AOP proxies** (JDK dynamic proxy or
CGLIB). This has two important consequences visible in this codebase:

1. **Only external calls are intercepted.** If a method inside
   `StudentServiceImpl` called another `@Cacheable` method on `this`
   directly (`this.getStudentByID(id)`), caching would be **bypassed**,
   because the call never goes through the proxy. In this class every
   cached method is called from outside (e.g., a controller), so this
   isn't currently an issue — but it's a common bug source.
2. **Only public methods on Spring beans are proxied**, and the class is
   correctly registered with `@Service` so Spring manages it as a bean.

---

## 3. The Core Annotations

### 3.1 `@Cacheable` — read-through caching

```java
@Cacheable(cacheNames = CACHE_NAME)
public List<StudentResponse> getAllStudentsList() { ... }

@Cacheable(cacheNames = CACHE_NAME, key = "#id")
public StudentResponse getStudentByID(Integer id) { ... }
```

- On first call, the method executes, hits the database via
  `studentRepository`, and the result is stored under a cache key.
- On subsequent calls **with the same key**, the database is never
  touched — the stored `StudentResponse` (or list) is returned directly.
- Use `@Cacheable` for **read** operations where the result doesn't change
  often between calls.

### 3.2 `@CachePut` — always execute, but update the cache

```java
@CachePut(cacheNames = CACHE_NAME, key = "#result.id")
public StudentResponse createStudent(StudentRequest studentRequest) { ... }

@CachePut(cacheNames = CACHE_NAME, key = "#result.id")
public StudentResponse updateStudent(Integer id, StudentRequest studentRequest) { ... }
```

- Unlike `@Cacheable`, the method body **always runs** (it always hits the
  DB) — `@CachePut` never skips execution.
- After the method returns, the result is written into the cache under
  the computed key, so a subsequent `@Cacheable` read for that same key
  gets the fresh value instead of a stale one (for that one entry).
- Use it for **create/update** operations where you want the cache kept
  in sync with what was just written.

### 3.3 `@CacheEvict` — remove stale entries

```java
@CacheEvict(cacheNames = CACHE_NAME, key = "#id")
public void deleteStudent(Integer id) { ... }
```

- Removes the entry for the given key from the cache after the method
  runs successfully.
- Use it on **delete** operations, or anywhere a cached value must be
  invalidated rather than replaced.
- `@CacheEvict(cacheNames = CACHE_NAME, allEntries = true)` is a variant
  that clears the *entire* cache region in one call — useful for bulk
  operations.

### 3.4 `@Caching` (not used here, but worth knowing)

When a method needs more than one caching annotation of the **same type**
(Java doesn't allow repeating an annotation directly), you combine them:

```java
@Caching(
    evict = {
        @CacheEvict(cacheNames = CACHE_NAME, key = "#id"),
        @CacheEvict(cacheNames = "AllStudents")
    }
)
public void deleteStudent(Integer id) { ... }
```

---

## 4. Cache Keys — how `key` and SpEL work

Spring computes a key for every cache operation. If you omit `key`,
Spring builds one automatically from **all method arguments**
(via `SimpleKeyGenerator`) — that's what happens implicitly for
`getAllStudentsList()`, which takes no arguments, so it always resolves
to a single fixed key.

When `key` is specified, it's a **SpEL (Spring Expression Language)**
expression evaluated against the method's context:

| Expression      | Meaning                                                            |
|------------------|---------------------------------------------------------------------|
| `#id`            | The value of the `id` method parameter                             |
| `#result.id`     | The `id` field of the method's **return value** (only valid for `@CachePut`/after-invocation contexts, not `@Cacheable`) |
| `#studentRequest.email` | A field/getter accessed off a parameter object                |
| `#root.methodName` | The name of the cached method                                    |
| `#root.args[0]`  | Positional access to arguments                                     |

`#result` is what lets `createStudent` and `updateStudent` cache the
*newly generated or updated* entity by its database ID — the ID isn't
known until after `studentRepository.save()` runs, so it can only be
referenced post-invocation, which is exactly what `@CachePut` supports.

---

## 5. `cacheNames` vs Cache Regions

`cacheNames = CACHE_NAME` (here, `"StudentServiceCache"`) defines a named
**cache region** — think of it as a namespace/bucket. Within that bucket,
individual entries are distinguished by their **key**.

A subtlety in this code: `getAllStudentsList()` and `getStudentByID(id)`
share the **same cache name** (`StudentServiceCache`) but use **different
key shapes** — one has no explicit key (defaults to a constant
`SimpleKey.EMPTY`), the other keys by `#id`. That's valid because keys
just need to be unique *within the region*, but it means the region
holds a mix of "the whole list" and "individual students," which is
worth knowing when reasoning about eviction (see §6).

---

## 6. The Cache-Consistency Gap in This Implementation

This is the most important real-world lesson this file demonstrates.

- `getAllStudentsList()` is cached under one fixed key.
- `createStudent`, `updateStudent`, and `deleteStudent` only update/evict
  the **single-student key** (`#result.id` or `#id`).
- **None of the write operations evict or refresh the all-students list
  entry.**

Effect: once `getAllStudentsList()` has been called once, it will keep
returning the same stale list forever — even after students are added,
edited, or removed — until the app restarts or the cache expires.

To fix this, the list cache would also need to be invalidated on every
write, e.g.:

```java
@CacheEvict(cacheNames = CACHE_NAME, key = "'allStudents'")
// or allEntries = true, or a separate cacheNames region for the list
```

or by giving the list its own cache name and evicting it explicitly in
`createStudent`, `updateStudent`, and `deleteStudent` via `@Caching`.

---

## 7. Conditional Caching (not present, but commonly paired)

Two attributes let you control *whether* caching happens, useful to know
when extending this service:

```java
@Cacheable(cacheNames = CACHE_NAME, key = "#id", condition = "#id > 0")
@Cacheable(cacheNames = CACHE_NAME, key = "#id", unless = "#result == null")
```

- `condition` — evaluated **before** invocation; if false, caching is
  skipped entirely (method still runs normally).
- `unless` — evaluated **after** invocation, against `#result`; if true,
  the result is computed but **not stored**.

---

## 8. In-Memory vs Distributed Caching

Because no `CacheManager` bean or `spring.cache.type` property is
configured, Spring Boot auto-configures a `ConcurrentMapCacheManager`:

- Backed by a plain `ConcurrentHashMap` per cache name.
- Fast, zero external dependencies — good for demos/learning.
- **Not shared across instances** (breaks in a multi-node deployment) and
  has **no eviction policy, TTL, or size limit** by default — entries
  live until evicted programmatically or the JVM restarts.

For production use, this project could swap in:
- **Caffeine** (`spring-boot-starter-cache` + `caffeine` dependency) —
  still in-memory/single-node, but adds TTL, max-size, and eviction
  strategies.
- **Redis** (`spring-boot-starter-data-redis`) — distributed, shared
  across instances, supports TTL natively.

Swapping providers requires **no changes** to
`@Cacheable`/`@CachePut`/`@CacheEvict` usage — that's the point of the
abstraction; only configuration changes.

---

## 9. Quick Reference

| Annotation     | Runs method body? | Typical use          | Key source                      |
|----------------|--------------------|-----------------------|----------------------------------|
| `@Cacheable`   | Only on cache miss | Reads (`get...`)      | method args                     |
| `@CachePut`    | Always             | Create / update       | often `#result.<field>`         |
| `@CacheEvict`  | Always             | Delete / invalidate   | method args (or `allEntries`)   |

---

## 10. Suggested Improvements to This Code

1. Evict or refresh the `getAllStudentsList()` entry on every create,
   update, and delete (§6).
2. Move `CACHE_NAME` to `application.yml`/a constants class rather than
   an instance field, since it's effectively a compile-time constant.
3. Consider a dedicated cache name for the list vs. individual students,
   so `allEntries = true` on writes doesn't need to wipe single-student
   entries too.
4. Add `unless`/`condition` guards if `null` or error-like responses
   should never be cached.
