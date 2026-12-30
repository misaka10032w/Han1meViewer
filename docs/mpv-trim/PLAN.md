# mpv 按需重编译方案（Han1meViewer 定制版）

> **✅ 已实施完成（2026-11-15）**，最终成果：
> - 基线升级：ffmpeg **n7.0.2-dev → n7.1.1**、mpv **→ v0.42.0**、NDK r28b
> - arm64 release APK：**20 → 13.88 MB**（含此前 packaging 优化共 **39 → 13.88 MB，-64%**）
> - 四架构分发包：arm64 13.88 / v7a 13.50 / x86_64 14.19 / x86 14.02 MB
> - strip 后原生库（arm64 未压缩）：av 全家 6.3 MB + libmpv 5.9 MB + libc++ 1.25 MB
> - 已真机验证：PJZ110 (Android 16) debug/release 双变体启动、libmpv 加载、
>   MPVLib init 正常（logcat 确认 libavcodec 61.19.101 = n7.1.1）
> - AAR 位于 `app/libs/mpv-android-lite-0.1.7.aar`；MpvKernel.kt 有两处小 API 适配
>   （tag 版 `getPropertyBoolean` 返回可空、EventObserver 新增 MPVNode 重载）
> - WSL 构建环境保留在 `~/mpv-lite`，重编入口 `bash /mnt/d/fftrim/build_all.sh native|aar`
> - 注意：AAR 阶段必须先 strip prefix 与 libc++_shared（原 CI 环节，本地路径默认缺失）
>
> **✅ 2026-12-14 重编：带上崩溃符号信息**（详见第七节）：
> - 全部 44 个 `.so` 都有 GNU build ID；带 DWARF 的未 strip 库归档在
>   `D:\fftrim\symbols\20261214-211706\`（198 MB）；符号已于当天上传到 Firebase 的 release 应用
> - AAR 整体只大了 43 KB；旧 AAR 备份在 `D:\fftrim\mpv-android-lite-0.1.7.aar.bak-before-buildid`
> - 重编入口改为 `bash /mnt/d/fftrim/start_buildid.sh --wait --clean <架构...>`（24 核约 1.5 分钟/架构）
> - 已验证：模拟器启动、libmpv 加载、MPVLib init 正常；第四节的播放回归清单**尚未重跑**
>
> **✅ 2026-12-30 修复重编：**
> - FFmpeg 协议补充 `httpproxy`（MPV + HTTP 代理播放 HTTPS）和 `data`（部分 HLS 的 data: URI）
> - mpv 应用 `mpv_android_fdsan_fork.patch`：Android 禁用 raw `clone()` 子进程路径，改走 fork，规避 Android fdsan SIGABRT
>   （补丁存于 `docs/mpv-trim/mpv_android_fdsan_fork.patch`；WSL `buildscripts/scripts/mpv.sh` 已加入幂等自动应用）
> - 应用侧在 `MPVLib.init()` 前设置 `ytdl=no`，并禁止自定义参数重新启用 ytdl
> - 应用侧修复 `http-proxy` / 插帧选项在关闭后残留的问题，并移除无效的 Vulkan 硬解选项
>   （历史保存的 Vulkan/Vulkan+ 值在设置页与内核均回落到 Auto；对应无用字符串资源已清理）
> - 本次重建了 FFmpeg 与 libmpv，**必须重新生成并上传 Crashlytics NDK 符号**（见第七节）
> - 未 strip 归档：`D:\fftrim\symbols\20261230-211707\`（44 个库，build ID 校验 44/44 通过）；
>   cSYM 已生成并上传到 Firebase release 应用。四个 ABI 均已确认含 `httpproxy`/`data` 协议且 `HAVE_CLONE=0`
> - 已通过 Debug/Release Kotlin 编译与 Debug APK 打包；Release APK 因本机未配置 release keystore 未产出
> - 2026-12-30 真机回归（PJZ110 / Android 16 / debug 包 / arm64-v8a）：MPV + HTTP 代理 + HTTPS、暂停/恢复、
>   清晰度 1080P→720P→1080P、硬解 Auto→SW→Auto、GPU NEXT 开→关、本地已下载视频（`content://` → `fd://`）
>   均通过；全程无 `ytdl_hook`/`Starting subprocess`/`fdsan`/`SIGABRT`，crash buffer 为空
> - 回归观察到：720P→1080P 切换瞬间 UI 曾短暂显示“视频加载失败/网络连接失败”，随后该 1080P URL 实际
>   `Opening done` 并把状态从 `ERROR` 自动恢复为 `PLAYING`、画面继续；疑似旧内核 `release()` 空 `loadfile`
>   的 END_FILE 事件与新内核 prepare 的竞态，未在本轮修复，建议单独跟踪


> 目标：把 `com.github.abdallahmehiz:mpv-android:v0.1.7` 里的 ffmpeg 全家桶
> 从"全量编译"换成按本应用实际播放场景的精简编译，只换 ffmpeg 的 8 个 `.so`，
> **libmpv / libplayer / libc++_shared 原样复用**，Java/Kotlin API 零改动。
> 支持后续扩展 x86 / x86_64 / armeabi-v7a 分架构包。

## 一、实测收益（arm64，ffmpeg 7.0.2 + NDK r21 本地交叉编译）

| | 未压缩 | APK 内 deflate 后 |
|---|---|---|
| 当前 AAR av 全家 8 个 .so | 19.55 MB | 9.76 MB |
| **精简版（推荐配置）** | **3.83 MB** | **~2.0 MB**（含 mbedtls 修正 +0.3） |
| 精简版不开 `--enable-small` | 5.48 MB | 2.37 MB |

- libavcodec 11.43 → 2.01 MB，libavformat 2.55 → 0.58 MB，libavfilter 4.02 → 0.15 MB
- **每架构 release APK 净省约 7.5~8 MB**（当前 arm64 release 20 MB → 约 12 MB）
- 音频解码器与 hevc 软解全保留只多花 ~0.3 MB（压缩后），不值得裁
- 工具链差异（新 NDK、-O2）预计 ±10~15%

多架构预估（按同比例外推，v7a/x86 为估算值）：

| ABI | 当前 av 全家(未压缩) | 精简后预估(未压缩) | 精简后 APK 内 |
|---|---|---|---|
| arm64-v8a | 19.55 MB | **3.83 MB（实测）** | ~2.0 MB |
| armeabi-v7a | 17.71 MB | ~3.8 MB | ~2.0 MB |
| x86_64 | 25.17 MB | ~5.0 MB | ~2.6 MB |
| x86 | 21.88 MB | ~4.3 MB | ~2.3 MB |

## 二、剪裁明细（对照当前 AAR 的全量构建）

> **⚠️ 已知限制（2026-11-16 决策：暂不补救）**：应用有 `video/*` 的 ACTION_VIEW
> intent-filter（外部文件可直接打开，格式不可控）。当前裁剪集下：
> - ✅ h264/hevc 系文件基本全通（MP4/MKV/TS/MOV + aac/mp3/ac3/flac/ogg 音频）
> - ❌ WebM(VP9/VP8/AV1)、AVI/RMVB/WMV/FLV/VOB 容器、DTS/PCM 音轨（有像无声）、
>   WAV（无声）、MKV 内嵌 PGS/VobSub 字幕
>
> 若需补救，在 ffmpeg.sh 的组件清单加回对应项后重编（压缩后增量进 APK）：
> - **A 档 +0.9MB**：vp9 vp8 + 解析器、dts、pcm_s16le pcm_s24le pcm_s32le pcm_u8
>   pcm_f32le、avi/mpegps demuxer、alac、theora、av1_mediacodec、pgssub、dvdsub
> - **B 档再加 +1.3MB**：dav1d（AV1 软解，依赖 buildall 里恢复 dav1d 组件）
> - **C 档再加 +0.7MB**：rv40/cook/sipr + rm demuxer、vc1 + asf demuxer（rmvb/wmv）

### 保留（应用实际用到）

| 类别 | 组件 | 为什么 |
|---|---|---|
| 视频软解 | h264, hevc, mpeg2video, mpeg4 | SW 档兜底；h264/hevc 为主，mpeg2/4 给老 MP4 兜底 |
| 硬解 wrapper | h264_mediacodec, hevc_mediacodec | 设置里 Auto/HW/HW+ 三档硬解 |
| 音频软解 | aac, aac_latm, mp3, flac, opus, vorbis, ac3, eac3 | 全部加起来压缩后 <0.2 MB，全留 |
| 解复用 | hls, mpegts, mov(mp4系), matroska, aac, flac, mp3, ogg, wav | HLS 段(TS/fMP4)、MP4 直链、本地文件 |
| 协议 | file, http, https, tcp, tls, crypto, pipe, **fd**, **httpproxy**, **data** | 网络流 + 本地下载经 `fd://` 播放；`httpproxy` 供 MPV 的 HTTP 代理 HTTPS 使用；`data` 供 HLS 的 data: URI 使用 |
| 码流过滤 | aac_adtstoasc, h264_mp4toannexb, hevc_mp4toannexb, **extract_extradata** | extract_extradata 是 MediaCodec 初始化必需 |
| 滤镜 | aformat/aresample/format/scale/null/anull/buffer 系 | libavfilter 是 mpv 硬依赖，留最小集 |
| 功能开关 | jni, mediacodec, mbedtls, gpl, version3, --enable-small | TLS/证书校验依赖 mbedtls；small 省 32% |

### 移除（当前 AAR 里有、应用用不到）

| 类别 | 移除内容 | 省多少（未压缩） |
|---|---|---|
| AV1 软解 | **dav1d**（整个 AV1 解码器） | ~2-3 MB |
| 其他视频解码器 | vp8/vp9/av1/theora/wmv/real/mjpeg/png/... 共 200+ 个 | ~4 MB |
| 其他音频解码器 | pcm 全家/ape/tta/amr/... | ~0.5 MB |
| 其他解复用器 | avi/flv/rtsp/dash/... 共 200+ 个 | ~1 MB |
| 其他协议 | rtmp/ftp/smb/rtsp/... | ~0.3 MB |
| 全部 encoder | 当前版留了 mjpeg/png（截图用，本应用无截图） | ~0.3 MB |
| 全部 muxer | 当前版留了 mov/matroska/mpegts（dump-cache 用，本应用未用） | ~0.3 MB |
| libavfilter 滤镜 | 400+ 个滤镜 | ~3.8 MB |

### 不动的部分
- `libmpv.so`（5.47 MB）：渲染器(gpu/gpu-next)、libass、Anime4K 的 GLSL 管线全在里面
- `libplayer.so`、`libc++_shared.so`
- `subfont.ttf` 已在 app 侧用 `ignoreAssetsPattern` 剔除，与本次无关

## 三、施工步骤

### 0. Fork 并建分支

Fork `abdallahmehiz/mpv-android`，**基于 `v0.1.7` tag** 建 `lite` 分支。
不要用 `master`/`library` 分支——已重构成 `MPVSession` API，与
`MpvKernel.kt` 用的 `MPVLib.EventObserver` 不兼容。

### 1. 替换 ffmpeg.sh

用本目录的 [ffmpeg-trimmed.sh](ffmpeg-trimmed.sh) 覆盖
`buildscripts/scripts/ffmpeg.sh`。

> **关键坑（实测踩过）**：ffmpeg 7.0.2 的 configure 对
> `--enable-protocol=a,b,c` 逗号列表在 protocol/demuxer/filter/bsf 类别
> 会静默忽略（configure 正常退出、组件没编、不报错）。必须用重复单标志。
> 脚本里已内置"hls demuxer 未启用即中止"的防御校验。
> 顺手删掉 `buildscripts/scripts/dav1d.sh` 在 `buildall.sh` 里的引用。

### 2. 多架构原生构建（WSL 或 Linux）

```bash
cd buildscripts
./download.sh                     # 装 SDK/NDK/源码（可符号链接现有 SDK）
./buildall.sh --arch armv7l mpv   # 默认就是 v7a；每次换架构先跑这个
./buildall.sh --arch arm64 mpv
./buildall.sh --arch x86 mpv
./buildall.sh --arch x86_64 mpv
# 每架构约 20~40 分钟；产物在 buildscripts/prefix/（按架构分后缀）
```

构建后自检（每架构都要过）：
```bash
llvm-nm prefix*/lib/libavformat.so.* | grep -c "ff_hls_demuxer"   # ≥1
llvm-nm prefix*/lib/libavformat.so.* | grep -c "ff_fd_protocol"   # ≥1
llvm-nm prefix*/lib/libavcodec.so.* | grep -c "mediacodec"        # ≥1
llvm-nm prefix*/lib/libavcodec.so.* | grep -c "dav1d"             # = 0
```

### 3. 组装 AAR

v0.1.7 的 `app/src/main/jniLibs` 是个指向构建产物的**软链接**（5 字节），
`app/build.gradle` 可能有下载预编译 deps 的任务（JitPack 能构建出带 .so 的
AAR，说明构建链路里有来源）。处理方式：

1. 删掉 `jniLibs` 软链接，建真实目录 `app/src/main/jniLibs/<abi>/`
2. 每架构从 `buildscripts/prefix*/lib/` 复制 8 个 `libav*.so` / `libsw*.so` /
   `libpostproc.so`（去掉 `.so.NN` 版本号后缀，对齐 AAR 现有命名），
   再放回**原版未动**的 `libmpv.so` / `libc++_shared.so`
3. `./gradlew :app:assembleRelease` 出 AAR（`libplayer.so` 由 ndk-build
   从 `app/src/main/jni/` 现编，自动链接你的精简 deps）
4. 版本号建议 tag `v0.1.7-lite.1`

### 4. 分发二选一

- **本地 AAR（推荐，个人项目最省事）**：AAR 拷到 Han1meViewer `app/libs/`，
  `implementation(files("libs/mpv-android-v0.1.7-lite.aar"))` 替换原依赖
- **JitPack**：fork 打 tag 推上去，`libs.versions.toml` 里
  `mpv = "v0.1.7-lite.1"`，仓库 `com.github.<你的GitHub名>:mpv-android`

### 5. app 侧多架构分包

后期要发 x86/x86_64/v7a 时，改 [app/build.gradle.kts](../../app/build.gradle.kts)：

```kotlin
splits {
    abi {
        isEnable = (gradle.startParameter.taskRequests.toString().contains("Release"))
        reset()
        include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
        isUniversalApk = false
    }
}
```

输出 4 个 APK，命名在 `androidComponents.onVariants` 里按
`output.filters` 取 ABI 后缀（当前写死了 `Han1meViewer-v${version}.apk`，
多架构时记得加上 `_${abi}`，否则 4 个包同名互相覆盖）。

## 四、回归测试清单（真机，每架构）

- [ ] MPV 内核：HLS 播放，各清晰度切换（协议 hls/mpegts/mov + http/https）
- [ ] MPV 内核：getchu 源 MP4 直链
- [ ] 本地下载视频播放（`fd://` 路径，含断点续播）
- [ ] 硬解三档：Auto / HW(mediacodec-copy) / HW+(mediacodec)
- [ ] **SW 纯软解档**（软解只剩 h264/hevc + 常见音频，本站内容应全过）
- [ ] Anime4K 超分各档（gpu 渲染器 GLSL，与本次改动无关但顺手验）
- [ ] `tls-verify` 开/关各播一次（mbedtls 路径）
- [ ] 断网重连、倍速、循环播放
- [ ] MPV 内核：HTTP 代理 + HTTPS 播放（需要 `httpproxy` 协议）
- [ ] MPV 内核：失败 URL / 0 字节视频重复播放，确认无 `ytdl_hook` 子进程、无 `fdsan`/SIGABRT
- [ ] 插帧开启后关闭，确认关闭立即生效（不需重启应用）
- [ ] Vulkan/Vulkan+ 选项不再显示；历史设置值自动回落到 Auto
- [ ] x86/x86_64：模拟器安装 + 播放（注意 x86 软解无 SIMD，模拟器靠宿主 CPU + MediaCodec）

**2026-12-30 真机回归记录**（PJZ110 / Android 16 / debug 包 / arm64-v8a）：

| 项目 | 结果 |
|---|---|
| MPV + HTTP 代理 + HTTPS（1080P） | ✅ `http-proxy,http://192.168.2.105:7890`；`Opening done`；h264 Mediacodec 硬解；画面正常、时长 06:55 |
| 暂停 / 恢复 | ✅ `pause=true` → `PLAYING -> PAUSED`；`pause=false` → `PAUSED -> PLAYING`，画面推进 |
| 清晰度 1080P → 720P → 1080P | ✅ 720P/1080P URL 均 `Opening done` 并自动 `PLAYING`；切回 1080P 瞬间 UI 短暂误报“网络连接失败”，约 0.8 秒后 `ERROR -> PLAYING` 自动恢复（竞态，见文首） |
| 硬解 Auto → SW → Auto | ✅ SW：`hwdec,no`、`Using software decoding.` 且出画面；Auto：`hwdec,auto`、`Using hardware decoding (mediacodec-copy).` |
| GPU NEXT 开 → 关 | ✅ 开：`vo,gpu-next`（libplacebo）可播放；关：`vo,gpu` 恢复 |
| 本地已下载 `fd://` | ✅ 下载列表“本地观看”：`content://…/408325_480P.mp4` → `Detached FD = 222`，实际出画面并推进，时长 16:46 |
| ytdl / fdsan 崩溃 | ✅ 全程无 `ytdl_hook`、`youtube-dl`、`Starting subprocess`、`fdsan`、`unique_fd`、`SIGABRT`；crash buffer 为空、PID 不变 |
| 未覆盖 | HLS、HW / HW+ 显式档位、`tls-verify` 开关、断点续播、x86 / x86_64 模拟器（本机无 AVD） |

## 五、故障对照表（出问题往回加）

| 症状 | 加回的 configure 项 |
|---|---|
| 某链接打不开/黑屏无日志 | 对应 demuxer（如 dash）；先 `adb logcat -s mpv` 看 lavf 报错 |
| 有画面无声音 | 对应音频 decoder/parser |
| MediaCodec 初始化失败 | 确认 `--enable-jni --enable-mediacodec` 和 extract_extradata bsf 在 |
| https 播放失败 | 确认 mbedtls 构建成功、tls/https 协议在（本机实验没编 TLS，正式构建必须带） |
| MPV + HTTP 代理 + HTTPS 立即打开失败 | 确认 `httpproxy` 协议在（`CONFIG_HTTPPROXY_PROTOCOL 1`） |
| 加载失败后 SIGABRT：`fdsan ... unique_fd ... expected to be unowned` | 检查 `ytdl=no` 是否在 `MPVLib.init()` 前设置；确认 mpv 应用了 `mpv_android_fdsan_fork.patch`（特性列表无 `clone`） |
| `dlopen failed: library "libavcodec.so.61" not found` | soname 不匹配——没用 fork 锁定的 ffmpeg 版本，重对 depinfo.sh |
| 本地文件打不开 | fd/file/pipe 协议缺失 |

## 六、长期维护

- **上游 fork 更新**：`buildscripts/include/depinfo.sh` 锁版本。升 ffmpeg
  大版本 = soname 变（libavcodec.so.61 → .62）= libmpv 必须一起重编，
  那就要动 `mpv.sh`（顺带可 `-Dlua=disabled` 再省 ~0.4 MB）
- **升级 Han1meViewer 播放需求**（如将来加字幕/更多格式）：往第二节的
  保留清单里加组件，重新 buildall 即可，脚本骨架不用动
- 本机实验产物：`D:\fftrim`（源码 + 3 个配置构建树，~1.5 GB，可删）

## 七、崩溃符号信息（Crashlytics NDK，2026-12-14 实施）

MPV 的 native 崩溃要在 Crashlytics 里看到可读堆栈，需要三样东西，缺一不可：

1. **GNU build ID**：Crashlytics 靠它把崩溃地址和符号对上。此前 libmpv 和 libav* 都没有。
2. **未 strip 的库**：`build_all.sh aar` 的 strip 是原地覆盖，之前未 strip 版本没有任何留存。
3. **DWARF（`-g`）**：只有符号表能到函数名，带 DWARF 才能到源码行。ffmpeg 的 configure 默认带 `-g`；
   mpv 等 meson 依赖的 cross file 是 `buildtype = 'release'`，不带。

### 改动

| 位置 | 改动 | 作用 |
|---|---|---|
| WSL `buildscripts/buildall.sh`（补丁脚本 `D:\fftrim\patch_buildid.py`，幂等） | `LDFLAGS` 追加 `-Wl,--build-id` | ffmpeg 等 configure 依赖带上 build ID |
| 同上，meson cross file | 新增 `[properties]`：`c_args = ['-g']`、`c_link_args = ['-Wl,--build-id']` | libmpv 等 meson 依赖带上 build ID 与 DWARF；buildtype 仍是 release，优化等级不变 |
| `D:\fftrim\build_all.sh` 的 `aar` 阶段 | strip **之前**把 `prefix/*/lib/*.so` 归档到 `D:\fftrim\symbols\<时间戳>\<ABI>\`；AAR 打完后补入 `obj/local` 的未 strip `libplayer.so` 和 NDK sysroot 的未 strip `libc++_shared.so`；写 `MANIFEST.txt` | 未 strip 产物不再丢 |
| `D:\fftrim\start_buildid.sh` | 带符号信息的重编入口 | 见下面的流程 |
| `D:\fftrim\check_symbols_archive.sh` | 逐一比对归档里未 strip 库与 AAR 里已 strip 库的 build ID | 防止归档与发布的二进制对不上 |

这些改动只影响归档的未 strip 产物，AAR 里的库 strip 之后不残留任何调试段。体积上 ffmpeg 各库只大了
build ID 那一百来字节；libmpv 每架构大了约 22 KB（`.text` +10.8 KB、`.rodata` +8.8 KB），原因没有查明。

### 重编流程

```bash
# 都在 WSL 里执行。--clean 在改了编译/链接参数后必须带：ffmpeg 走 make，
# 不会因为 LDFLAGS 变了就重新链接出带 build ID 的 .so
bash /mnt/d/fftrim/start_buildid.sh --wait --clean arm64 armv7l x86_64 x86
bash /mnt/d/fftrim/build_all.sh aar       # 归档 + strip + ndk-build + AAR
bash /mnt/d/fftrim/fix_libcpp.sh          # strip libc++_shared、重打 AAR、拷到 app/libs/
bash /mnt/d/fftrim/check_symbols_archive.sh /mnt/d/fftrim/symbols/<时间戳>   # 44 个库的 build ID 必须全部对得上
```

`start_buildid.sh` 是脱钩运行的，但 WSL 在没有任何 wsl.exe 会话连着时会停掉整个发行版、后台进程一起没。
从 Windows 侧调用务必带 `--wait`；在 WSL 终端里跑则保持终端开着。

### 上传符号

符号按 build ID 存在 Firebase 服务端，**每次重编 AAR 传一次即可**，之后用同一个 AAR 发的每个版本都自动覆盖，
app 的 CI 不需要未 strip 库。

离线生成已验证可用（Windows，JDK 25，7 秒，44 个文件共 78 MB）：

```powershell
java -jar <Gradle 缓存>/firebase-crashlytics-buildtools-3.0.8.jar -generateNativeSymbols `
  -unstrippedLibrariesDir D:\fftrim\symbols\<时间戳> -symbolFileCacheDir <输出目录> -symbolGenerator csym
```

- 必须用 `csym`：自带的 Windows 版 `dump_syms.exe` 处理不了这批 ELF，`breakpad` 模式直接 exit=1。
- 别在仓库目录下跑：它会把 `dump_syms.exe` 解压到当前目录的 `.crashlytics\`。
- 上传（2026-12-14 已实测：44 个文件全部返回 200，约 2.5 分钟）。先 `npx firebase-tools login`（浏览器授权），再执行：

  ```powershell
  java -jar <jar> -uploadNativeSymbols -symbolGenerator csym -symbolFileCacheDir <cSYM 目录> `
    -androidApplicationId com.yenaly.han1meviewer -googleAppId <release 应用的 App ID>
  ```

  - 上传时也必须带 `-symbolGenerator csym`。漏了会按 Breakpad 格式解析，报 `Could not find valid module record for Breakpad file`。
  - 上传成功后工具会删掉本地的 cSYM 文件；未 strip 归档不受影响，需要时重新生成即可。
  - App ID 取自本地 `app/google-services.json`（不入库）里 `client[].client_info.mobilesdk_app_id`。文件里有两个 client，
    要用 `package_name` 为 `com.yenaly.han1meviewer` 的那个，即 release 应用；debug 包是另一个，别选错。

归档目录不要删：忘传符号或将来补传都靠它。libc++_shared.so 的未 strip 版取自 NDK r28b sysroot
（目录名是 triple，不是 ABI 名），换 NDK 版本后要重新取。

**2026-12-30 修复重编注意**：本次 FFmpeg（协议清单）与 mpv（fdsan fork 补丁）都重新编译，
`libavformat/libavcodec/libavutil/libmpv/libplayer` 的 build ID 全部变化。发布前必须：

1. 用 `build_all.sh aar` 生成新的未 strip 归档并确认 `check_symbols_archive.sh` 通过；
2. 重新执行 `-generateNativeSymbols ... -symbolGenerator csym`；
3. 再用 `-uploadNativeSymbols ... -symbolGenerator csym` 上传到 release 应用；
4. 不传新符号会导致新版本的 native 崩溃栈无法从 build ID 匹配到符号。

### 遗留

- mbedtls、lua 是 make 构建且没有 `-g`，链接进 libavformat / libmpv 的那部分帧只有函数名、没有行号。
- 重编后的播放回归清单（第四节）已于 2026-12-30 真机补跑主要项，结果见第四节；HLS、HW/HW+、x86 模拟器仍未覆盖。

## 附：实验方法备忘

本次数据来自 ffmpeg 7.0.2 官方源码 + 本机 NDK r21 clang 交叉编译
（Windows 上用 Git Bash configure + busybox-w32 当 make 的 SHELL +
NDK 自带 make，`LN_S` 覆盖为 `cp -f` 绕过 Windows 符号链接权限）。
压缩率按 APK 内实测 deflate（当前 AAR arm64 全套 50% 保留率）核算。
若在 WSL 里复现，直接用标准工具链即可，无需这些绕路。
