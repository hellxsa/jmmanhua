# JM 漫画（Android 原生客户端）

针对 `https://comic18j-neo.com/` 的第三方安卓漫画客户端。v2 起改为 **原生界面 + 隐藏 WebView 取数 + 原生阅读器**：首页、书架、搜索、设置、漫画详情和阅读页全部由原生控件绘制，不再把站点页面直接当作应用界面。

- 原生深色外壳：深色底、红色强调色、Material 3 风格顶栏与底部导航（首页 / 书架 / 搜索 / 设置）。
- 站点仅作为数据与登录会话来源：隐藏 WebView 负责通过 Cloudflare、保持 Cookie、执行站点脚本，然后由注入的 JS 提取结构化 JSON。
- 阅读器直接加载 CDN 图片（WebP），不经过 WebView，支持纵向连续阅读、进度保存、下一章。
- 广告在隐藏 WebView 的网络层被拦截，阅读器本身不含任何广告。

## 更新记录

- **v2.0.5**：修复书架“续读”在多章节作品上失效的问题——阅读进度统一按详情页的漫画 ID 归档（章节页的 `aid` 只是章节 photo id，之前会与书架的 albumId 对不上），点书签即可准确定位上次章节与页码；同时把书签点击改为整行响应（原先行内的删除按钮会吞掉点击，导致点了没反应）；保存时顺带合并旧版本按章节 ID 留下的重复进度。
- **v2.0.4**：书架支持“一键续读”——点击书签直接进入上次阅读的章节与页码（有进度时）；没有进度则打开详情页；长按书签仍可打开详情页查看章节目录。
- **v2.0.3**：减少重复人机验证——验证通过后把 Cookie 写入磁盘（`CookieManager.flush()`），进程被杀也不再丢失 `cf_clearance`；同时记住验证通过的实际镜像域名，下次直接访问该域名，不再每次从默认入口跳到新域名重新验证；线路失效时自动退回默认入口。
- **v2.0.2**：修复阅读页图片错乱——站点把部分章节图片按水平条带倒序打乱，阅读器现在按 `scramble_id` 与 `md5(章节号 + 文件名)` 计算分段数并在本地还原；同时按图片真实宽高修正排版，长图不再被压扁。
- **v2.0.1**：修复“页面内容解析失败”类问题——提取脚本失败时自动重试，并把真实的脚本错误与页面地址显示出来；脚本资源缺失时给出明确提示；替换旧 WebView 可能不支持的 `Element.closest`。

## 功能

### 首页
- 原生卡片网格展示站点首页漫画（封面、标题、分类、热度）。
- 顶部「继续阅读」横幅：显示最近阅读的漫画和页码，点击直接回到上次位置。
- 刷新按钮、错误重试、加载状态。

### 书架
- 本地收藏，按收藏时间倒序排列。
- 卡片显示封面、标题和阅读进度（第 N / M 页）。
- 点击直接续读上次的章节与页码；没有进度时打开详情页；长按可打开详情页查看章节目录。
- 右侧按钮删除收藏。
- 数据仅保存在本机 `SharedPreferences`，不上传。

### 搜索
- 原生搜索框，支持站点搜索接口。
- 最近 10 条搜索历史，点击即搜，可一键清空。
- 结果分页加载（「加载更多」），显示总数。
- 清空输入框时自动回到搜索历史。

### 漫画详情
- 原生页面：封面、标题、作者、标签、页数、章节列表（站点提供简介时一并显示）。
- 章节列表（单章作品显示「开始阅读」；多章作品按阅读顺序列出）。
- 收藏 / 取消收藏；「继续阅读」按钮回到上次章节与页码。
- 每个章节行显示该章阅读进度。

### 阅读器
- 原生纵向连续阅读，纯黑背景，沉浸式全屏。
- 点击画面切换顶栏 / 底栏；返回键退出。
- 底部进度条可拖动跳页，显示「当前页 / 总页数」。
- 自动保存当前章节与页码；退出、切后台、旋转屏幕都会保存。
- 读完自动提示进入下一章（若存在）。
- 图片按屏幕宽度采样解码，内存 LRU 缓存，滑动时按需加载并释放远处页面。
- 自动识别站点打乱图并逐条带还原（见下文「图片反打乱」）。

### 设置
- 广告拦截开关（默认开启）。
- 登录 / 退出登录（可见 WebView 登录页，Cookie 与隐藏加载器共享）。
- 清除图片缓存、清除搜索历史、查看关于信息。
- 年龄确认：首次启动需确认已满 18 周岁。

## 架构

```
MainActivity            原生外壳：首页 / 书架 / 搜索 / 设置 / 年龄门 / 登录入口
├── SiteLoader          隐藏 WebView：Cookie 引导、Cloudflare 会话、资源拦截、JS 提取
│   └── assets/js/      extract_home / extract_search / extract_album / extract_photo
├── AlbumActivity       原生详情：元数据、章节、收藏、继续阅读
├── ReaderActivity      原生阅读器：纵向分页、进度、下一章
├── LoginActivity       可见 WebView 登录
├── ImageLoader         CDN 图片下载 + 采样 + LRU 缓存 + 反打乱
├── Scramble            计算打乱分段数并按条带还原图片
├── ProgressStore       按漫画 ID 保存章节与页码
├── Bookmarks           本地书架
├── AdBlocker           域名 / 路径黑名单与第三方隔离
└── Prefs               设置、搜索历史、年龄确认、站点线路
```

### 数据获取

站点没有可用的公开 JSON API，直接 HTTP 请求会返回 `403`（Cloudflare）。因此：

1. `SiteLoader` 在 Activity 内容视图下方挂一个 360×640、不接收触摸的 WebView（必须保持可见与合成，完全隐藏会让验证组件停止工作）。
2. WebView 使用系统默认 UA（不覆盖，避免与 `Sec-CH-UA` 客户端提示冲突），启用 JavaScript 与 DOM Storage，共享全局 Cookie。
3. 首次加载前写入站点引导 Cookie（`cover=1`、`cover3=1`、`shuntflag=1`、`guide=1`）。
4. 不依赖 `onPageFinished`（站点资源多，完成事件可能很晚），改为定时轮询注入 `assets/js/extract_*.js`：先探测页面是否就绪（加载中 / 挑战页 / 空页面），就绪后再取 JSON。
5. 原生界面解析 JSON 并渲染；阅读器再按提取出的 CDN URL 直接下载图片。
6. 遇到 Cloudflare 人机验证时，约 5 秒后显示顶部提示条并把 WebView 置前；进入验证模式 2.5 秒后自动刷新一次挑战页（首次加载常常不渲染 Turnstile 组件），用户勾选后自动隐藏提示条并继续加载。

提取脚本：

| 页面 | 脚本 | 输出 |
| --- | --- | --- |
| `/` | `extract_home.js` | 漫画卡片列表（id、标题、封面、分类、热度、链接） |
| `/search/photos?...` | `extract_search.js` | 搜索结果、总数、是否有下一页 |
| `/album/{id}` | `extract_album.js` | 标题、封面、作者、标签、页数、章节列表 |
| `/photo/{id}` | `extract_photo.js` | 漫画 ID、章节 ID、标题、图片列表（URL、宽高比）、下一章、`scramble_id` |

### 图片反打乱

站点对 `aid ≥ scramble_id` 的章节图片按水平条带打乱，并倒序存储。阅读器本地还原：

```
if (aid < scramble_id)            段数 = 0（未打乱）
else if (aid < 268850)            段数 = 10
else:
    x   = aid < 421926 ? 10 : 8
    段数 = (md5(str(aid) + 文件名去扩展名) 末位数字 % x) * 2 + 2
```

还原时从下往上把条带拼回，第一段吸收 `h % 段数` 的余数。分段数按图片 URL 中的 `aid` 与文件名计算，不使用 `scramble_id` 作为分段数。该算法已在真实 CDN 图片上逐张校验。

### 阅读进度

- `ProgressStore` 以**详情页漫画 ID** 为键保存：章节 ID、漫画标题、页码（0 基）、总页数、封面、更新时间。
- 阅读器优先使用调用方传入的漫画 ID（详情页 / 书架），章节页内联脚本里的 `aid` 仅作为兜底，确保单章与多章作品的进度都能与书架对上。
- 保存时同时按漫画 ID 与章节 ID 去重，旧版本按章节 ID 留下的进度会被合并。
- 阅读器在页面切换、拖动进度条结束、`onPause`、`onSaveInstanceState` 时保存。
- 旋转屏幕或进程重建时从 `savedInstanceState` 恢复页码。
- 进度仅保存在本机，不依赖站点账号。

## 广告拦截

| 层级 | 位置 | 说明 |
| --- | --- | --- |
| 隐藏加载器网络层 | `SiteLoader.shouldInterceptRequest` | 始终屏蔽 `jquery.f_361.js`、`adblock-photo.js`；按开关拦截广告 / 统计域名 |
| 第三方隔离 | `AdBlocker` | 除站点及其镜像、Cloudflare 等必要组件外，子资源一律拦截 |
| 重资源裁剪 | `SiteLoader.isHeavyResource` | 隐藏加载器不加载图片、字体、媒体，只保留 HTML/JS/CSS |
| 阅读器 | `ImageLoader` | 只请求提取出的 CDN 图片，不加载任何站点脚本或广告 |

广告拦截关闭时，隐藏加载器仍会屏蔽反广告检测脚本和重资源，以保证提取稳定；开关只影响普通广告 / 第三方域名拦截。

## 构建

仓库附带构建好的安装包：

- `dist/JM-Manga-v2.0.5.apk`（144,148 字节，minSdk 24，targetSdk 30，v2/v3 已签名）
- SHA-256：`B5DC1B0281708239182A80A6666E5CB95DD32E178591B393F02DD6A28D442AFF`

### 无 Gradle 构建（本仓库 APK 的生成方式）

`build-manual/build.ps1` 直接调用 aapt2 / javac / d8 / zipalign / apksigner：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File build-manual/build.ps1
```

环境：Build-Tools 35.0.0、Platform android-35、JDK 8（javac）+ JDK 17（d8 / apksigner）。脚本会覆盖输出 `dist/JM-Manga-v2.0.5.apk`。
签名使用 `build-manual/debug.keystore`（口令 `android`，别名 `androiddebugkey`），仅用于本地安装测试。

### Android Studio / Gradle

环境要求：JDK 17、Android SDK Platform 34、Build-Tools 34.0.0。

```bash
./gradlew assembleDebug
# 或 ./gradlew assembleRelease
```

输出：

- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release.apk`

release 默认使用 debug 签名；正式分发请配置自己的签名。

## 目录结构

```
JMViewer/
├── app/src/main/
│   ├── java/com/jmcomic/viewer/
│   │   ├── MainActivity.java      # 原生外壳、四栏导航、首页/搜索/书架/设置
│   │   ├── AlbumActivity.java     # 原生漫画详情与章节
│   │   ├── ReaderActivity.java    # 原生纵向阅读器与进度
│   │   ├── LoginActivity.java     # 可见 WebView 登录
│   │   ├── SiteLoader.java        # 隐藏 WebView 会话与 JS 提取
│   │   ├── ImageLoader.java       # CDN 图片下载、采样、缓存、反打乱
│   │   ├── Scramble.java          # 计算打乱分段数并按条带还原图片
│   │   ├── ProgressStore.java     # 按漫画保存章节/页码
│   │   ├── Bookmarks.java         # 本地书架
│   │   ├── AdBlocker.java         # 广告域名与第三方隔离
│   │   ├── Prefs.java             # 设置、搜索历史、年龄确认、站点线路
│   │   ├── Album.java             # 首页/搜索卡片模型
│   │   ├── AlbumDetail.java       # 详情模型
│   │   ├── ReaderPage.java        # 阅读页模型
│   │   ├── AlbumAdapter.java      # 首页/搜索网格适配器
│   │   └── LibraryAdapter.java    # 书架列表适配器
│   ├── assets/js/
│   │   ├── extract_home.js
│   │   ├── extract_search.js
│   │   ├── extract_album.js
│   │   └── extract_photo.js
│   ├── res/layout/                # 原生界面布局
│   └── res/drawable/              # 卡片、按钮、图标
├── build-manual/                  # 无 Gradle 构建脚本与清单
├── dist/JM-Manga-v2.0.5.apk
├── build.gradle
└── settings.gradle
```

## 使用说明

1. 安装 APK，首次启动确认已满 18 周岁。
2. 首页浏览站点漫画；点击卡片进入原生详情页。
3. 详情页选择章节开始阅读；已读作品会显示「继续阅读」。
4. 阅读器点击画面切换控制栏，拖动底部进度条跳页；返回键退出。
5. 详情页星标收藏；书架中点击书签直接续读，长按查看章节目录，右侧按钮删除。
6. 搜索页输入关键词回车；清空输入框回到搜索历史。
7. 设置页可登录站点、切换广告拦截、清除缓存与搜索历史。

## 已知限制

- 站点依赖 Cloudflare 会话。首次启动或会话过期时，隐藏 WebView 需要几秒完成挑战；期间显示加载状态。`cf_clearance` 本身有有效期，过期后仍需再验证一次。
- 站点可能重定向到镜像域名（如 `18comic.vip`）。App 会记住验证通过的域名并优先复用，线路失效时自动退回默认入口。
- 阅读进度只保存在本机，卸载应用或清除数据后丢失。
- 本仓库未包含自动化 UI 测试；APK 已通过签名、清单、DEX 与资源静态校验。

## 免责声明

本应用是第三方客户端，不存储、不托管、不提供任何漫画内容，所有内容均来自用户访问的网站。
请遵守你所在地区的法律法规，仅限 18 岁以上成年人使用。广告拦截可能影响目标网站的运营，请自行判断是否使用。
