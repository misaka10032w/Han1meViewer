package com.yenaly.han1meviewer.logic

import android.annotation.SuppressLint
import android.util.Log
import com.yenaly.han1meviewer.constant.EMPTY_STRING
import com.yenaly.han1meviewer.constant.HanimeConstants.HANIME_URL
import com.yenaly.han1meviewer.logic.model.HanimeResolution
import com.yenaly.han1meviewer.constant.LOCAL_DATE_FORMAT
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.prefs.Preferences.isAlreadyLogin
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.exception.LoginStateExpiredException
import com.yenaly.han1meviewer.logic.exception.ParseException
import com.yenaly.han1meviewer.logic.model.CreatorUploadingItem
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.HanimePreview
import com.yenaly.han1meviewer.logic.model.HanimeSearchResult
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.logic.model.HomePage
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.model.MySubscriptions
import com.yenaly.han1meviewer.logic.model.Playlists
import com.yenaly.han1meviewer.logic.model.PostCommentResult
import com.yenaly.han1meviewer.logic.model.ResolutionLinkMap
import com.yenaly.han1meviewer.logic.model.SubscriptionItem
import com.yenaly.han1meviewer.logic.model.SubscriptionVideosItem
import com.yenaly.han1meviewer.logic.model.UserAccount
import com.yenaly.han1meviewer.logic.model.VideoComments
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.util.ext.applicationContext
import com.yenaly.han1meviewer.util.toVideoCode
import kotlinx.datetime.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Comment
import org.jsoup.nodes.Element
import org.jsoup.select.Elements

/**
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2023/07/31 031 16:43
 */
object Parser {

    /**
     * 所需 Regex
     */
    object Regex {
        val videoSource = Regex("""const source = '(.+)'""")
        val viewAndUploadTime = Regex("""(觀看次數|观看次数)：(.+次) *(\d{4}-\d{2}-\d{2})""")

        // AV 站的 CDN 節點（t26 / t27 / t30 等）可能已失效，需要統一切換成可用的 t33
        val avCdnHost = Regex("""^(\s*(?:https?:)?//)t\d+\.cdn2020\.com(?=[/:]|\z)""", RegexOption.IGNORE_CASE)

        // 同影片不同版本（#variation-switcher-bar）：資料在頁尾腳本的版本表 JSON 陣列，
        // 陣列內的物件不含巢狀陣列，非貪婪匹配到第一個 `];` 即為陣列結尾
        val playbackVersions = Regex(
            """\bvar\s+playbackVersions\s*=\s*(\[.*?])\s*;""",
            RegexOption.DOT_MATCHES_ALL,
        )
        // 頁面標記的當前版本 key（影片頁 `<video>` 來源即該版本）
        val activeVersionKey = Regex("""\bvar\s+activeKey\s*=\s*"([^"]*)"""")
        // 版本只給單條 sd 連結時，從檔名推斷清晰度，如 `409596-v1-1080p.mp4` → 1080
        val resolutionInUrl = Regex("""-(\d+)p\.""", RegexOption.IGNORE_CASE)
    }

    fun extractTokenFromLoginPage(body: String): String {
        val parseBody = Jsoup.parse(body).body()
        return parseBody.selectFirst("input[name=_token]")?.attr("value")
            ?: throw ParseException("Can't find csrf token from login page.")
    }

    fun homePageVer2(body: String): PageState<HomePage> {
        val isAVSite = Preferences.baseUrl == HANIME_URL[3]
        val parseBody = Jsoup.parse(body).body()
        val csrfToken = parseBody.selectFirst("input[name=_token]")?.attr("value") // csrf token
        val homePageParse = parseBody.select("div[id=home-rows-wrapper] > div")

        // 用户信息
        val userInfo = parseBody.selectFirst("div[id=user-modal-dp-wrapper]")
        val avatarUrl: String? = userInfo?.selectFirst("img")?.absUrl("src")
        val username: String? = userInfo?.getElementById("user-modal-name")?.text()
        val userHomePageLink = parseBody.getElementById("user-modal-trigger")?.attr("href")?:""

        if (isAlreadyLogin && isLoginStateExpired(userHomePageLink, username)) {
            return PageState.Error(LoginStateExpiredException(getString(R.string.login_state_expired)))
        }

        val userIdRegex = Regex("""/user/(\d+)""")
        val userId: String = userIdRegex.find(userHomePageLink)?.groupValues?.get(1) ?: ""
        Log.i("userInfo","name:$username;id:$userId")

        // 头图及其描述
        val bannerCSS = parseBody.selectFirst("div[id=home-banner-wrapper]")
        val bannerImg = bannerCSS?.previousElementSibling()
        val bannerTitle = bannerImg?.selectFirst("img")?.attr("alt")
            .logIfParseNull(Parser::homePageVer2.name, "bannerTitle")
        val bannerPic = bannerImg?.select("img")?.let { imgList ->
            imgList.getOrNull(1)?.absUrl("src") ?: imgList.getOrNull(0)?.absUrl("src")
        }?.logIfParseNull(Parser::homePageVer2.name, "bannerPic")
        val bannerDesc = bannerCSS?.selectFirst("h4")?.ownText()
        val bannerVideoCodeScript = parseBody.select("script")
            .firstOrNull{ it.data().contains("watch?v=")}
            ?.data()
        val regex = Regex("""watch\?v=(\d+)""")
        var bannerVideoCode = bannerVideoCodeScript?.let { script ->
            regex.find(script)?.groupValues?.get(1)
        }
        // 目前先判断注释里的，以后可能会有变化
        if (bannerVideoCode == null) {
            bannerCSS?.traverse { node, _ ->
                if (node is Comment) {
                    node.data.toVideoCode()?.let {
                        bannerVideoCode = it
                        return@traverse
                    }
                }
            }
        }
        bannerVideoCode.logIfParseNull(Parser::homePageVer2.name, "bannerVideoCode")
        val banner = if (bannerTitle != null && bannerPic != null) {
            HomePage.Banner(
                title = bannerTitle, description = bannerDesc,
                picUrl = bannerPic, videoCode = bannerVideoCode,
            )
        } else null

        // 主页模块
        val latestReleaseClass = homePageParse.getOrNull(0) // 最新上市
        val latestUploadClass = homePageParse.getOrNull(1)  //最新上传
        val ecchiAnimeClass = homePageParse.getOrNull(2)  //里番
        val shortEpisodeAnimeClass = homePageParse.getOrNull(3)  // 泡面番
        val motionAnimeClass = homePageParse.getOrNull(5)  // Motion Anime
        val threeDCGClass = homePageParse.getOrNull(6)  //3DCG
        val twoPointFiveDAnimeClass = homePageParse.getOrNull(7)  // 2.5D
        val twoDAnimeClass = homePageParse.getOrNull(8)  // 2D
        val aiGeneratedClass = homePageParse.getOrNull(10)  // AI生成
        val mmdClass = homePageParse.getOrNull(11)  //  MMD
        val cosplayClass = homePageParse.getOrNull(12)  // Cosplay
        val watchingNowClass = homePageParse.getOrNull(13)  // 他们在看

        val newAnimeTrailerClass = homePageParse.getOrNull(if (isAVSite) 13 else 12)

        val latestReleaseList = latestReleaseClass.extractHanimeInfo()
        val latestHanimeList = mutableListOf<HanimeInfo>()
        if (isAVSite){
            latestHanimeList.addAll(latestUploadClass.extractHanimeInfo())
        } else {
            latestHanimeList.addAll(latestUploadClass.extractHanimeInfo())
        }
        val ecchiAnimeList = ecchiAnimeClass.extractHanimeInfo()
        val shortEpisodeAnimeList = shortEpisodeAnimeClass.extractHanimeInfo()
        val motionAnimeList = motionAnimeClass.extractHanimeInfo()
        val threeDCGList = threeDCGClass.extractHanimeInfo()
        val twoPointFiveDAnimeList = twoPointFiveDAnimeClass.extractHanimeInfo()
        val twoDAnimeList = mutableListOf<HanimeInfo>()
        if (isAVSite){
            twoDAnimeList.addAll(twoDAnimeClass.extractHanimeInfo())
        } else {
            twoDAnimeList.addAll(twoDAnimeClass.extractHanimeInfo())
        }

        val aiGeneratedList = aiGeneratedClass.extractHanimeInfo()
        val mmdList = mmdClass.extractHanimeInfo()
        val cosplayList = cosplayClass.extractHanimeInfo()
        val watchingNowList = watchingNowClass.extractHanimeInfo()

        val newAnimeTrailerList = mutableListOf<HanimeInfo>()
        if (isAVSite){
            newAnimeTrailerList.addAll(newAnimeTrailerClass.extractHanimeInfo())
        } else {
            val newAnimeTrailerItems =
                newAnimeTrailerClass?.select("a")
            newAnimeTrailerItems?.forEach { newAnimeTrailerItem ->
                val videoCode = newAnimeTrailerItem.attr("href").toVideoCode()

                val coverUrl = newAnimeTrailerItem.selectFirst("img")?.attr("src")
                val title = newAnimeTrailerItem.selectFirst("div.home-rows-videos-title")?.text()
                if (title == null || coverUrl == null || videoCode == null) return@forEach
                newAnimeTrailerList.add(
                    HanimeInfo(
                        title = title,
                        coverUrl = coverUrl,
                        videoCode = videoCode,
                        duration = "",
                        currentArtist = null,
                        views = null,
                        uploadTime = null,
                        genre = null,
                        itemType = HanimeInfo.SIMPLIFIED
                    )
                )
            }
        }

        // emit!
        return PageState.Success(
            HomePage(
                csrfToken,
                avatarUrl, username, banner = banner,
                latestHanime = latestHanimeList,
                latestRelease = latestReleaseList,
                ecchiAnime = ecchiAnimeList,
                shortEpisodeAnime = shortEpisodeAnimeList,
                twoPointFiveDAnime = twoPointFiveDAnimeList,
                threeDCG = threeDCGList,
                motionAnime = motionAnimeList,
                twoDAnime = twoDAnimeList,
                aiGenerated = aiGeneratedList,
                mmd = mmdList,
                cosplay = cosplayList,
                watchingNow = watchingNowList,
                newAnimeTrailer = newAnimeTrailerList,
                userId = userId
            )
        )
    }

    private fun isLoginStateExpired(userHomePageLink: String, username: String?): Boolean {
        return userHomePageLink.contains("/login") || username.isNullOrBlank()
    }

    private fun getString(resId: Int) = applicationContext.getString(resId)
    fun Element?.extractHanimeInfo(selector: String = "div[class^=horizontal-card]"): MutableList<HanimeInfo> {
        val resultList = mutableListOf<HanimeInfo>()
        this?.select(selector)?.forEach { item ->
            hanimeNormalItemVer2(item)?.let { hanimeInfo ->
                resultList.add(hanimeInfo)
            }
        }
        return resultList
    }

    fun hanimeSearch(body: String): PageState<HanimeSearchResult> {
        val parseBody = Jsoup.parse(body).body()
        val maxPage = parseSearchMaxPage(parseBody)
        val allContentsClass =
            parseBody.getElementsByClass("content-padding-new").firstOrNull()
        val allSimplifiedContentsClass =
            parseBody.getElementsByClass("home-rows-videos-wrapper").firstOrNull()

        // emit!
        if (allContentsClass != null) {
            return hanimeSearchNormalVer2(allContentsClass, maxPage)
        } else if (allSimplifiedContentsClass != null) {
            return hanimeSearchSimplified(allSimplifiedContentsClass, maxPage)
        }
        return PageState.Success(HanimeSearchResult(emptyList(), maxPage))
    }

    private fun hanimeNormalItemVer2(hanimeSearchItem: Element): HanimeInfo? {
        val title =
            hanimeSearchItem.selectFirst("div.title, h4.video-title")?.text()?.trim()
                .logIfParseNull(Parser::hanimeNormalItemVer2.name, "title")
        val coverUrl =
            hanimeSearchItem.select("img").getOrNull(0)?.absUrl("src")
                .logIfParseNull(Parser::hanimeNormalItemVer2.name, "coverUrl")
        val videoCode =
            hanimeSearchItem.select("a").getOrNull(0)?.absUrl("href")?.toVideoCode()
                .logIfParseNull(Parser::hanimeNormalItemVer2.name, "videoCode")
        if (title == null || coverUrl == null || videoCode == null) return null
        val durationAndViews = hanimeSearchItem.select("div[class^=thumb-container]")
        val duration = durationAndViews.select("div[class^=duration]").text()
        val views = durationAndViews.select("div[class^=stat-item]").getOrNull(1)?.text()
        val subtitleElement = hanimeSearchItem.selectFirst("div.subtitle, div.video-meta-data")
        val artistAndUploadTime = subtitleElement?.text()?.trim().orEmpty()
        var artist = ""
        var uploadTime = ""
        if (artistAndUploadTime.contains("•")) {
            val parts = artistAndUploadTime.split("•").map { it.trim() }
            artist = parts.getOrNull(0).orEmpty()
            uploadTime = parts.getOrNull(1).orEmpty()
        } else {
            artist = subtitleElement?.selectFirst("a")?.text()?.trim().orEmpty()
            uploadTime = subtitleElement?.selectFirst("span.subtitle-time, span")?.text()?.trim().orEmpty()
        }
        val infoBoxes = hanimeSearchItem.selectFirst(".stats-container .stat-item")
        val reviews = infoBoxes?.ownText()?.trim() ?: ""
        val playlistItemId = hanimeSearchItem.id()
            .takeIf { it.startsWith("playlist-item-") }
            ?.substringAfter("playlist-item-")
        return HanimeInfo(
            title = title,
            coverUrl = coverUrl,
            videoCode = videoCode,
            duration = duration.logIfParseNull(Parser::hanimeNormalItemVer2.name, "duration"),
            currentArtist = artist,
            views = views.logIfParseNull(Parser::hanimeNormalItemVer2.name, "views"),
            uploadTime = uploadTime,
            genre = null,
            playlistItemId = playlistItemId,
            itemType = HanimeInfo.NORMAL,
            reviews = reviews
        )
    }

    // 每一个简化版视频单元
    private fun hanimeSimplifiedItem(hanimeSearchItem: Element): HanimeInfo? {
        val videoCode = hanimeSearchItem.attr("href").toVideoCode()
            .logIfParseNull(Parser::hanimeSimplifiedItem.name, "videoCode")
        val coverUrl = hanimeSearchItem.selectFirst("img")?.attr("src")
            .logIfParseNull(Parser::hanimeSimplifiedItem.name, "coverUrl")
        val title = hanimeSearchItem.selectFirst("div[class=home-rows-videos-title]")?.text()
            .logIfParseNull(Parser::hanimeSimplifiedItem.name, "title")
        if (videoCode == null || coverUrl == null || title == null) return null
        // 新番預告的搜索結果會在封面左上角顯示發佈日期，例如「11月27日」。
        val uploadTime = hanimeSearchItem
            .selectFirst("div.video-card-inner > div.hidden-xs")
            ?.text()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
        return HanimeInfo(
            title = title,
            coverUrl = coverUrl,
            videoCode = videoCode,
            uploadTime = uploadTime,
            itemType = HanimeInfo.SIMPLIFIED
        )
    }

    // 出来后是正常视频单元的页面用这个
    private fun hanimeSearchNormalVer2(
        allContentsClass: Element,
        maxPage: Int,
    ): PageState<HanimeSearchResult> {
        val hanimeSearchList = mutableListOf<HanimeInfo>()
        val hanimeSearchItems =
            allContentsClass.select("div[class^=horizontal-card]")
        if (hanimeSearchItems.isEmpty()) {
            return PageState.NoMoreData
        } else {
            hanimeSearchItems.forEach { hanimeSearchItem ->
                hanimeNormalItemVer2(hanimeSearchItem)?.let(hanimeSearchList::add)
            }
        }
        Log.d("search_result", "$hanimeSearchList")
        return PageState.Success(HanimeSearchResult(hanimeSearchList, maxPage))
    }

    // 出来后是简化版视频单元的页面用这个
    private fun hanimeSearchSimplified(
        allSimplifiedContentsClass: Element,
        maxPage: Int,
    ): PageState<HanimeSearchResult> {
        val hanimeSearchList = mutableListOf<HanimeInfo>()
        val hanimeSearchItems = allSimplifiedContentsClass.children()
        if (hanimeSearchItems.isEmpty()) {
            return PageState.NoMoreData
        } else hanimeSearchItems.forEach { hanimeSearchItem ->
            hanimeSimplifiedItem(hanimeSearchItem)?.let(hanimeSearchList::add)
        }
        return PageState.Success(HanimeSearchResult(hanimeSearchList, maxPage))
    }

    /**
     * AV 站的 CDN 節點可能已失效，這裡統一修正成可用的節點；其餘站點原樣返回。
     */
    private fun fixAvCdnHost(url: String): String {
        if (Preferences.baseUrl != HANIME_URL[3]) return url
        return Regex.avCdnHost.replace(url) { "${it.groupValues[1]}t33.cdn2020.com" }
    }

    /**
     * 解析同一影片的不同版本（站點 `#variation-switcher-bar`，如「通常版 / 全裸版」）。
     *
     * 站點在影片頁頁尾腳本內嵌 `var playbackVersions = [...]`（每項含 key / title /
     * duration_text / qualities，缺 qualities 時只有單條 sd 連結），以
     * `#variation-switcher-bar button[data-var-key]` 渲染切換按鈕，`var activeKey` 標記當前版本。
     * 這裡以按鈕順序為準（按鈕即使用者可見的版本），找不到按鈕時按腳本順序。
     *
     * @return 版本列表（僅多版本且每個版本都有可用連結時非空，單版本不展示切換入口）
     * 與頁面標記的當前版本 key（無法確定時為 null）
     */
    private fun parseVideoVersions(parseBody: Element): Pair<List<HanimeVideo.Version>, String?> {
        val empty = emptyList<HanimeVideo.Version>() to null
        val script = parseBody.select("script")
            .firstOrNull { it.data().contains("playbackVersions") }?.data() ?: return empty
        val versionsJson = Regex.playbackVersions.find(script)?.groups?.get(1)?.value ?: return empty

        val versionByKey = LinkedHashMap<String, HanimeVideo.Version>()
        runCatching {
            val array = JSONArray(versionsJson)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val key = item.optString("key").takeIf { it.isNotBlank() } ?: continue
                val videoUrls = parseVersionVideoUrls(item)
                if (videoUrls.isEmpty()) continue
                versionByKey[key] = HanimeVideo.Version(
                    key = key,
                    title = item.optString("title").ifBlank { key },
                    durationText = item.optString("duration_text").takeIf { it.isNotBlank() },
                    videoUrls = videoUrls,
                )
            }
        }.onFailure { Log.w("parseVideoVersions", "playbackVersions parse failed", it) }
        if (versionByKey.isEmpty()) return empty

        val bar = parseBody.getElementById("variation-switcher-bar")
        val barButtons = bar?.select("button[data-var-key]")
        // 按鈕順序即展示順序；無按鈕時按腳本順序
        val orderedKeys = barButtons?.map { it.attr("data-var-key") }
            ?.filter { versionByKey.containsKey(it) }
            ?.takeIf { it.isNotEmpty() }
            ?: versionByKey.keys.toList()
        val activeKey = Regex.activeVersionKey.find(script)?.groups?.get(1)?.value
            ?: barButtons?.firstOrNull { it.hasClass("active") }?.attr("data-var-key")
        val versions = orderedKeys.mapNotNull(versionByKey::get)
        return versions.takeIf { it.size > 1 }.orEmpty() to
                activeKey?.takeIf { key -> versions.any { it.key == key } }
    }

    /**
     * 版本物件 → 清晰度 → 連結映射：優先取 `qualities`（清晰度 → 連結），
     * 否則取單條 `sd` 連結（網頁把它當 720p 播放，檔名帶清晰度時以檔名為準）。
     */
    private fun parseVersionVideoUrls(item: JSONObject): ResolutionLinkMap {
        val resolution = HanimeResolution()
        val qualities = item.optJSONObject("qualities")
        if (qualities != null && qualities.length() > 0) {
            qualities.keys().forEach { quality ->
                val link = qualities.optString(quality).takeIf { it.isNotBlank() }
                    ?: return@forEach
                resolution.parseResolution(quality, fixAvCdnHost(link))
            }
        } else {
            val sd = item.optString("sd").takeIf { it.isNotBlank() }
                ?: return resolution.toResolutionLinkMap()
            val height = Regex.resolutionInUrl.find(sd)?.groups?.get(1)?.value ?: "720"
            resolution.parseResolution(height, fixAvCdnHost(sd))
        }
        return resolution.toResolutionLinkMap()
    }

    fun hanimeVideoVer2(body: String): PageState<HanimeVideo> {
        val parseBody = Jsoup.parse(body).body()
        val csrfToken = parseBody.selectFirst("input[name=_token]")?.attr("value") // csrf token

        val currentUserId =
            parseBody.selectFirst("input[name=like-user-id]")?.attr("value") // current user id

        val title = parseBody.getElementById("shareBtn-title")?.text()
            .throwIfParseNull(Parser::hanimeVideoVer2.name, "title")

        var likeStatus = parseBody.selectFirst("[name=like-status]")
            ?.attr("value")
        Log.i("likeStatus", likeStatus.toString())
        if (!likeStatus.isNullOrEmpty()) {
            likeStatus = "1"
        }
        var unlikeStatus = parseBody.selectFirst("[name=unlike-status]")
            ?.attr("value")
        if (!unlikeStatus.isNullOrEmpty()) {
            unlikeStatus = "1"
        }
        val likesCount = parseBody.selectFirst("input[name=likes-count]")
            ?.attr("value")?.toIntOrNull()
        val unlikesCount = parseBody.selectFirst("input[name=unlikes-count]")
            ?.attr("value")?.toIntOrNull()
        val videoDetailWrapper = parseBody.selectFirst("div[class=video-details-wrapper]")
        val videoCaptionText = videoDetailWrapper?.selectFirst("div[class^=video-caption-text]")
        val chineseTitle = videoCaptionText?.previousElementSibling()?.ownText()
        val introduction = videoCaptionText?.ownText()
        val uploadTimeWithViews = videoDetailWrapper?.selectFirst("div > div > div")?.text()
        val uploadTimeWithViewsGroups = uploadTimeWithViews?.let {
            Regex.viewAndUploadTime.find(it)?.groups
        }
        val uploadTime = uploadTimeWithViewsGroups?.get(3)?.value?.let { time ->
            runCatching {
                LocalDate.parse(time, LOCAL_DATE_FORMAT)
            }.getOrNull()
        }

        val views = uploadTimeWithViewsGroups?.get(2)?.value

        val tags = parseBody.getElementsByClass("single-video-tag")
        val tagListWithLikeNum = mutableListOf<String>()
        tags.forEach { tag ->
            val child = tag.childOrNull(0)
            if (child != null && child.hasAttr("href")) {
                tagListWithLikeNum.add(child.text())
            }
        }
        val tagList = tagListWithLikeNum.map {
            it.substringBefore(" (")
                .removePrefix("#")
                .trim()
        }
        val myListCheckboxWrapper = parseBody.select("div[class~=playlist-checkbox-wrapper]")
        val myListInfo = mutableListOf<HanimeVideo.MyList.MyListInfo>()
        myListCheckboxWrapper.forEach {
            val listTitle = it.selectFirst("span")?.ownText()
                .logIfParseNull(Parser::hanimeVideoVer2.name, "myListTitle", loginNeeded = true)
            val listInput = it.selectFirst("input")
            val listCode = listInput?.attr("id")
                .logIfParseNull(Parser::hanimeVideoVer2.name, "myListCode", loginNeeded = true)
            val isSelected = listInput?.hasAttr("checked") == true
            if (listTitle != null && listCode != null) {
                myListInfo += HanimeVideo.MyList.MyListInfo(
                    code = listCode, title = listTitle, isSelected = isSelected
                )
            }
        }
        val isWatchLater = parseBody.getElementById("playlist-save-checkbox")
            ?.selectFirst("input")?.hasAttr("checked") == true
        val myList = HanimeVideo.MyList(isWatchLater = isWatchLater, myListInfo = myListInfo)

        val playlistWrapper = parseBody.selectFirst("div.video-playlist-wrapper")
            ?: parseBody.selectFirst("div[id=video-playlist-wrapper]")
        val playlist = playlistWrapper?.let {
            val playlistVideoList = mutableListOf<HanimeInfo>()
            val playlistScroll = it.getElementById("playlist-scroll")
            if (playlistScroll != null) {
                val children = playlistScroll.children()
                if (children.firstOrNull()?.hasClass("playlist-hover-wrap") == true) {
                    // 新版页面结构
                    val playlistName = it.selectFirst("#playlist-top-block h4 a")?.text()
                    children.forEach { child ->
                        val dataHref = child.attr("data-href")
                        val videoCode = dataHref.toVideoCode()
                            .throwIfParseNull(Parser::hanimeVideoVer2.name, "videoCode")
                        val thumbContainer = child.selectFirst(".thumb-container")
                        val coverUrl = thumbContainer?.selectFirst("img.main-thumb")?.absUrl("src")
                            .throwIfParseNull(Parser::hanimeVideoVer2.name, "playlistEachCoverUrl")
                        val title = child.selectFirst("h4.video-title a")?.text()
                            .throwIfParseNull(Parser::hanimeVideoVer2.name, "playlistEachTitle")
                        val duration = thumbContainer?.selectFirst(".duration")?.text()
                        val statItems = thumbContainer?.select(".stat-item")
                        val reviews = statItems?.firstOrNull()?.ownText()?.trim()
                        val views = statItems?.getOrNull(1)?.text()
                        val isPlaying = child.hasClass("videos-scroll")
                        val artist = child.selectFirst(".meta-author a")?.text()
                        val genre = child.selectFirst(".meta-stats a")?.text()
                        val uploadTime = child.selectFirst(".meta-stats span")?.text()
                        playlistVideoList.add(
                            HanimeInfo(
                                title = title, coverUrl = coverUrl,
                                videoCode = videoCode,
                                duration = duration.logIfParseNull(
                                    Parser::hanimeVideoVer2.name,
                                    "$title duration"
                                ),
                                views = views.logIfParseNull(
                                    Parser::hanimeVideoVer2.name,
                                    "$title views"
                                ),
                                isPlaying = isPlaying,
                                itemType = HanimeInfo.NORMAL,
                                currentArtist = artist,
                                reviews = reviews,
                                genre = genre,
                                uploadTime = uploadTime
                            )
                        )
                    }
                    HanimeVideo.Playlist(playlistName = playlistName, video = playlistVideoList)
                } else {
                    // 旧版页面结构（兼容兜底）
                    val playlistName = it.selectFirst("div > div > h4")?.text()
                    children.forEach { parent ->
                        if (parent.tagName() == "a") {
                            return@forEach
                        }
                        val videoCode = parent.selectFirst("div > a")?.absUrl("href")?.toVideoCode()
                            .throwIfParseNull(Parser::hanimeVideoVer2.name, "videoCode")
                        val cardMobilePanel = parent.selectFirst("div[class^=card-mobile-panel]")
                        val eachTitleCover = cardMobilePanel?.select("div > div > div > img")?.getOrNull(1)
                        val eachIsPlaying = cardMobilePanel?.select("div > div > div > div")
                            ?.firstOrNull()
                            ?.text()
                            ?.contains("播放") == true
                        val cardMobileDuration = cardMobilePanel?.select("div[class*=card-mobile-duration]")
                        val eachDuration = cardMobileDuration?.firstOrNull()?.text()
                        val eachViews = cardMobileDuration?.getOrNull(2)?.text()
                        val playlistEachCoverUrl = eachTitleCover?.absUrl("src")
                            .throwIfParseNull(Parser::hanimeVideoVer2.name, "playlistEachCoverUrl")
                        val playlistEachTitle = eachTitleCover?.attr("alt")
                            .throwIfParseNull(Parser::hanimeVideoVer2.name, "playlistEachTitle")
                        val artist = cardMobilePanel?.selectFirst("a.card-mobile-user")?.text()
                        val infoBoxes = cardMobilePanel?.select("div.card-mobile-duration.card-playlist-large")
                        val reviews = infoBoxes?.firstOrNull()?.ownText()?.trim()
                        playlistVideoList.add(
                            HanimeInfo(
                                title = playlistEachTitle, coverUrl = playlistEachCoverUrl,
                                videoCode = videoCode,
                                duration = eachDuration.logIfParseNull(
                                    Parser::hanimeVideoVer2.name,
                                    "$playlistEachTitle duration"
                                ),
                                views = eachViews.logIfParseNull(
                                    Parser::hanimeVideoVer2.name,
                                    "$playlistEachTitle views"
                                ),
                                isPlaying = eachIsPlaying,
                                itemType = HanimeInfo.NORMAL,
                                currentArtist = artist,
                                reviews = reviews
                            )
                        )
                    }
                    HanimeVideo.Playlist(playlistName = playlistName, video = playlistVideoList)
                }
            } else {
                null
            }
        }

        val relatedAnimeList = mutableListOf<HanimeInfo>()
        val relatedTabContent = parseBody.getElementById("related-tabcontent")

        relatedTabContent?.also {
            val children = it.childOrNull(0)?.children()
            val isSimplified =
                children?.getOrNull(0)?.select("a")?.getOrNull(0)
                    ?.getElementsByClass("home-rows-videos-div")
                    ?.firstOrNull() != null
            if (isSimplified) {
                for (each in children) {
                    val eachContent = each.selectFirst("a")
                    val homeRowsVideosDiv =
                        eachContent?.getElementsByClass("home-rows-videos-div")?.firstOrNull()

                    if (homeRowsVideosDiv != null) {
                        val eachVideoCode = eachContent.absUrl("href").toVideoCode() ?: continue
                        val eachCoverUrl = homeRowsVideosDiv.selectFirst("img")?.absUrl("src")
                            .throwIfParseNull(Parser::hanimeVideoVer2.name, "eachCoverUrl")
                        val eachTitle =
                            homeRowsVideosDiv.selectFirst("div[class$=title]")?.text()
                                .throwIfParseNull(Parser::hanimeVideoVer2.name, "eachTitle")
                        relatedAnimeList.add(
                            HanimeInfo(
                                title = eachTitle, coverUrl = eachCoverUrl,
                                videoCode = eachVideoCode,
                                itemType = HanimeInfo.SIMPLIFIED
                            )
                        )
                    }
                }
            } else {
                relatedAnimeList.addAll(relatedTabContent.extractHanimeInfo())
//                children?.forEachStep2 { each ->
//                    Log.i("children",each.toString())
//                    relatedAnimeList.addAll(each.extractHanimeInfo())
////                    val item = each.select("div[class^=video-item-container]")[0]
////                    hanimeNormalItemVer2(item)?.let(relatedAnimeList::add)
//                }
            }
        }
        Log.d("related_anime_list", relatedAnimeList.toString())

        val hanimeResolution = HanimeResolution()
        val videoClass = parseBody.selectFirst("video[id=player]")
        val videoCoverUrl = videoClass?.absUrl("poster").orEmpty()
        val videos = videoClass?.children()
        if (!videos.isNullOrEmpty()) {
            videos.forEach { source ->
                // 站点用 size 表示高度（720/1080/2160），不要再补 "P"：
                // 2160 需要映射成 4K，其他分辨率也应由解析层统一处理。
                val resolution = source.attr("size").ifBlank { source.attr("label") }
                val sourceUrl = fixAvCdnHost(source.absUrl("src"))
                val videoType = source.attr("type")
                hanimeResolution.parseResolution(resolution, sourceUrl, videoType)
            }
        } else {
            val playerDivWrapper = parseBody.selectFirst("div[id=player-div-wrapper]")
            playerDivWrapper?.select("script")?.let { scripts ->
                for (script in scripts) {
                    val data = script.data()
                    if (data.isBlank()) continue
                    val result =
                        Regex.videoSource.find(data)?.groups?.get(1)?.value ?: continue
                    hanimeResolution.parseResolution(null, fixAvCdnHost(result))
                    break
                }
            }
        }

        // 同影片不同版本（#variation-switcher-bar）：單版本影片返回空列表
        val (videoVersions, currentVersionKey) = parseVideoVersions(parseBody)

        val artistAvatarUrl = parseBody
            .select("div.video-details-wrapper > div > a > div > img[style*='position: absolute'][style*='border-radius: 50%']")
            .attr("src")
        val artistNameCSS = parseBody.getElementById("video-artist-name")
        val artistGenre = artistNameCSS?.nextElementSibling()?.text()?.trim()
        val artistName = artistNameCSS?.text()?.trim()
        val postCSS = parseBody.getElementById("video-subscribe-form")
        val post = postCSS?.let {
            val userId = it.selectFirst("input[name=subscribe-user-id]")?.attr("value")
            val artistId = it.selectFirst("input[name=subscribe-artist-id]")?.attr("value")
            val isSubscribed = it.selectFirst("input[name=subscribe-status]")?.attr("value")
            if (userId != null && artistId != null && isSubscribed != null) {
                HanimeVideo.Artist.POST(
                    userId = userId,
                    artistId = artistId,
                    isSubscribed = isSubscribed == "1"
                )
            } else null
        }
        val artist = if (artistName != null && artistGenre != null) {
            HanimeVideo.Artist(
                name = artistName,
                avatarUrl = artistAvatarUrl,
                genre = artistGenre,
                post = post,
            )
        } else null
        val originalComic = parseBody.selectFirst("a.video-comic-btn")?.attr("href")
        // 2025-11 改版後評論分批加載（每批 100 條），評論總數從影片頁的 tab 計數拿
        val commentCount = parseBody.selectFirst("#tab-comments-count")
            ?.text()?.trim()?.toIntOrNull()

        return PageState.Success(
            HanimeVideo(
                title = title, coverUrl = videoCoverUrl,
                chineseTitle = chineseTitle.logIfParseNull(
                    Parser::hanimeVideoVer2.name,
                    "chineseTitle"
                ),
                uploadTime = uploadTime.logIfParseNull(Parser::hanimeVideoVer2.name, "uploadTime"),
                views = views.logIfParseNull(Parser::hanimeVideoVer2.name, "views"),
                introduction = introduction.logIfParseNull(
                    Parser::hanimeVideoVer2.name,
                    "introduction"
                ),
                videoUrls = hanimeResolution.toResolutionLinkMap(),
                tags = tagList,
                myList = myList,
                playlist = playlist,
                relatedHanimes = relatedAnimeList,
                artist = artist.logIfParseNull(Parser::hanimeVideoVer2.name, "artist"),
                favTimes = likesCount,
                isFav = likeStatus == "1",
                unlikesCount = unlikesCount,
                isUnlike = unlikeStatus == "1",
                csrfToken = csrfToken,
                currentUserId = currentUserId,
                originalComic = originalComic,
                commentCount = commentCount,
                versions = videoVersions,
                currentVersionKey = currentVersionKey,
            )
        )
    }

    fun hanimePreview(body: String): PageState<HanimePreview> {
        val parseBody = Jsoup.parse(body).body()

        // latest hanime
        val latestHanimeList = mutableListOf<HanimeInfo>()
        val latestHanimeClass = parseBody.selectFirst("div[class$=owl-theme]")
        latestHanimeClass?.let {
            val latestHanimeItems = latestHanimeClass.select("div[class=home-rows-videos-div]")
            latestHanimeItems.forEach { latestHanimeItem ->
                val coverUrl = latestHanimeItem.selectFirst("img")?.absUrl("src")
                    .throwIfParseNull(Parser::hanimePreview.name, "coverUrl")
                val title = latestHanimeItem.selectFirst("div[class$=title]")?.text()
                    .throwIfParseNull(Parser::hanimePreview.name, "title")
                latestHanimeList.add(
                    HanimeInfo(
                        coverUrl = coverUrl,
                        title = title,
                        videoCode = EMPTY_STRING /* empty string here! */,
                        itemType = HanimeInfo.SIMPLIFIED
                    )
                )
            }
        }

        val contentPaddingClass = parseBody.select("div[class=content-padding] > div")
        val previewInfo = mutableListOf<HanimePreview.PreviewInfo>()
        for (i in 0 until contentPaddingClass.size / 2) {

            val firstPart = contentPaddingClass.getOrNull(i * 2)
            val secondPart = contentPaddingClass.getOrNull(i * 2 + 1)

            val videoCode = firstPart?.id()
            val title = firstPart?.selectFirst("h4")?.text()
            val coverUrl =
                firstPart?.selectFirst("div[class=preview-info-cover] > img")?.absUrl("src")
            val previewInfoContentClass =
                firstPart?.getElementsByClass("preview-info-content-padding")?.firstOrNull()
            val videoTitle = previewInfoContentClass?.selectFirst("h4")?.text()
            val brand = previewInfoContentClass?.selectFirst("h5")?.selectFirst("a")?.text()
            val releaseDate = previewInfoContentClass?.select("h5")?.getOrNull(1)?.ownText()

            val introduction = secondPart?.selectFirst("h5")?.text()
            val tagClass = secondPart?.select("div[class=single-video-tag] > a")
            val tags = mutableListOf<String>()
            tagClass?.forEach { tag: Element? ->
                tag?.let { tags.add(tag.text()) }
            }
            val relatedPicClass = secondPart?.select("img[class=preview-image-modal-trigger]")
            val relatedPics = mutableListOf<String>()
            relatedPicClass?.forEach { relatedPic: Element? ->
                relatedPic?.let { relatedPics.add(relatedPic.absUrl("src")) }
            }

            previewInfo.add(
                HanimePreview.PreviewInfo(
                    title = title,
                    videoTitle = videoTitle,
                    coverUrl = coverUrl,
                    introduction = introduction.logIfParseNull(
                        Parser::hanimePreview.name,
                        "$title introduction"
                    ),
                    brand = brand.logIfParseNull(Parser::hanimePreview.name, "$title brand"),
                    releaseDate = releaseDate.logIfParseNull(
                        Parser::hanimePreview.name,
                        "$title releaseDate"
                    ),
                    videoCode = videoCode.logIfParseNull(
                        Parser::hanimePreview.name,
                        "$title videoCode"
                    ),
                    tags = tags,
                    relatedPicsUrl = relatedPics
                )
            )
        }

        val header = parseBody.selectFirst("div[id=player-div-wrapper]")
        val headerPicUrl = header?.selectFirst("img")?.absUrl("src")
        val hasPrevious = parseBody.getElementsByClass("hidden-md hidden-lg").firstOrNull()
            ?.select("div[style*=left]")?.firstOrNull() != null
        val hasNext = parseBody.getElementsByClass("hidden-md hidden-lg").firstOrNull()
            ?.select("div[style*=right]")?.firstOrNull() != null

        return PageState.Success(
            HanimePreview(
                headerPicUrl = headerPicUrl.logIfParseNull(
                    Parser::hanimePreview.name,
                    "headerPicUrl"
                ),
                hasPrevious = hasPrevious,
                hasNext = hasNext,
                latestHanime = latestHanimeList,
                previewInfo = previewInfo
            )
        )
    }

    /**
     * 將「新番預告」搜索結果轉換成預覽頁使用的數據。
     *
     * 搜索結果只提供封面、標題、影片代碼和發佈日期；其餘欄位會在預覽頁
     * 顯示對應卡片時，再從影片詳情頁補充。
     */
    fun hanimePreviewFromSearch(list: List<HanimeInfo>): HanimePreview {
        return HanimePreview(
            headerPicUrl = list.firstOrNull()?.coverUrl,
            hasPrevious = false,
            hasNext = false,
            latestHanime = list,
            previewInfo = list.map { it.toPreviewInfo() },
        )
    }

    private fun HanimeInfo.toPreviewInfo(): HanimePreview.PreviewInfo {
        return HanimePreview.PreviewInfo(
            // 搜索結果只有中文短標題，先用 videoTitle 展示；詳情補全後再拆成主副標題。
            title = null,
            videoTitle = title,
            coverUrl = coverUrl,
            introduction = null,
            brand = currentArtist?.takeIf { it.isNotBlank() },
            releaseDate = uploadTime,
            videoCode = videoCode,
            tags = emptyList(),
            relatedPicsUrl = emptyList(),
        )
    }

    fun myListItems(body: String): PageState<MyListItems<HanimeInfo>> {
        val parseBody = Jsoup.parse(body).body()
        val csrfToken = parseBody.selectFirst("input[name=_token]")?.attr("value")
        val desc = parseBody.getElementById("playlist-show-description")?.ownText()
        val allHanimeClass = parseBody.getElementsByClass("horizontal-row").firstOrNull()
        val myListHanimeList = allHanimeClass.extractHanimeInfo("div[class^=user-tab-item-wrapper]")
        val maxPage = parseListMaxPage(parseBody)

        return PageState.Success(
            MyListItems(
                myListHanimeList,
                desc = desc,
                csrfToken = csrfToken,
                maxPage = maxPage,
            )
        )
    }

    fun myPlayListItems(body: String): PageState<MyListItems<HanimeInfo>> {
        val parseBody = Jsoup.parse(body).body()
        val csrfToken = parseBody.selectFirst("input[name=_token]")?.attr("value")
        val desc = parseBody.select("p.playlist-description").first()?.text()
        val allHanimeClass = parseBody.getElementsByClass("playlist-video-list").firstOrNull()
        val myListHanimeList = allHanimeClass.extractHanimeInfo("div[class^=user-tab-item-wrapper]")
        val maxPage = parseListMaxPage(parseBody)

        return PageState.Success(
            MyListItems(
                myListHanimeList,
                desc = desc,
                csrfToken = csrfToken,
                maxPage = maxPage,
            )
        )
    }

    fun onlineWatchHistoryItems(body: String): PageState<MyListItems<HanimeInfo>> {
        val parseBody = Jsoup.parse(body).body()
        val csrfToken = parseBody.selectFirst("input[name=_token]")?.attr("value")
        val allHanimeClass = parseBody.getElementsByClass("horizontal-row").firstOrNull()
        val items = allHanimeClass.extractHanimeInfo("div[class^=user-tab-item-wrapper]")
        return if (items.isEmpty()) {
            PageState.NoMoreData
        } else {
            PageState.Success(
                MyListItems(items, csrfToken = csrfToken, maxPage = parseListMaxPage(parseBody))
            )
        }
    }

    fun userAccountPage(body: String): PageState<UserAccount> {
        val parseBody = Jsoup.parse(body).body()
        extractFormError(parseBody)?.let { errorMessage ->
            return PageState.Error(IllegalStateException(errorMessage))
        }

        val csrfToken = parseBody.selectFirst("meta[name=csrf-token]")?.attr("content")
            ?: parseBody.selectFirst("input[name=_token]")?.attr("value")
        val avatarElement = parseBody.selectFirst("img#playlist-avatar")
        val avatarUrl = avatarElement?.absUrl("src")?.ifBlank { avatarElement.attr("src") }
            .throwIfParseNull(Parser::userAccountPage.name, "avatarUrl")
        val username = parseBody.selectFirst("input[name=name]")?.attr("value")?.trim()
            .throwIfParseNull(Parser::userAccountPage.name, "username")
        // 2026-11 網站改版：email 輸入框不再帶 name 屬性，改為 id="email"（且 disabled 唯讀），
        // 新版選擇器優先，舊版 input[name=email] 作為回退相容。
        val emailInput = parseBody.selectFirst("#email")
            ?: parseBody.selectFirst("input[name=email]")
        val email = emailInput?.attr("value")?.trim()
            .throwIfParseNull(Parser::userAccountPage.name, "email")
        // 網站將 email 設為 disabled（唯讀）時，App 端的編輯狀態與其保持同步
        val emailEditable = emailInput?.hasAttr("disabled") == false
        val userIdText = parseBody.selectFirst("div.profile-sub-stats-id")?.text()
            .throwIfParseNull(Parser::userAccountPage.name, "userId")
        val userId = Regex("""\d+""").find(userIdText)?.value
            .throwIfParseNull(Parser::userAccountPage.name, "userId")
        val joinedLabel = parseBody.selectFirst("#user-modal-created")?.text()?.trim()
        val statsText = parseBody.selectFirst("div.profile-sub-stats-new-line")?.text().orEmpty()
        val statNumbers = Regex("""\d+""").findAll(statsText)
            .mapNotNull { it.value.toIntOrNull() }
            .toList()

        return PageState.Success(
            UserAccount(
                csrfToken = csrfToken,
                avatarUrl = avatarUrl,
                username = username,
                email = email,
                userId = userId,
                joinedLabel = joinedLabel,
                subscriberCount = statNumbers.getOrElse(0) { 0 },
                videoCount = statNumbers.getOrElse(1) { 0 },
                emailEditable = emailEditable,
            )
        )
    }

    fun creatorUploadedItems(body: String): PageState<MyListItems<HanimeInfo>> {
        val parseBody = Jsoup.parse(body).body()
        val csrfToken = parseBody.selectFirst("input[name=_token]")?.attr("value")
        val allHanimeClass = parseBody.getElementsByClass("horizontal-row").firstOrNull()
        val items = allHanimeClass.extractHanimeInfo("div[class^=user-tab-item-wrapper]")
        return if (items.isEmpty()) {
            PageState.NoMoreData
        } else {
            PageState.Success(
                MyListItems(items, csrfToken = csrfToken, maxPage = parseListMaxPage(parseBody))
            )
        }
    }

    fun creatorUploadingItems(body: String): PageState<MyListItems<CreatorUploadingItem>> {
        val parseBody = Jsoup.parse(body).body()
        val csrfToken = parseBody.selectFirst("input[name=_token]")?.attr("value")
        val wrappers = parseBody.select("div.user-tab-item-wrapper")
        if (wrappers.isEmpty()) return PageState.NoMoreData

        val items = wrappers.mapNotNull { wrapper ->
            val card = wrapper.selectFirst("div.video-item-container") ?: return@mapNotNull null
            val link = card.selectFirst("a.video-link") ?: return@mapNotNull null
            val title = card.selectFirst("div.title")?.text()?.trim() ?: return@mapNotNull null
            val coverUrl = card.selectFirst("img.main-thumb")?.absUrl("src")?.ifBlank {
                card.selectFirst("img.main-thumb")?.attr("src")
            } ?: return@mapNotNull null
            val duration = card.selectFirst("div.duration")?.text()?.trim()
            val subtitleText = card.selectFirst("div.subtitle")?.text()?.trim().orEmpty()
            val artist = subtitleText.substringBefore("•").trim().ifBlank { null }
            val uploadTime = subtitleText.substringAfter("•", "").trim().ifBlank { null }
            val remoteVideoUrl = link.attr("href")
            val reviewStatus = card.selectFirst("div.stats-container div.stat-item")?.text()?.trim()
                ?: return@mapNotNull null
            val itemId = wrapper.id().substringAfterLast("-").ifBlank { title }

            CreatorUploadingItem(
                title = title,
                coverUrl = coverUrl,
                videoCode = itemId,
                duration = duration,
                currentArtist = artist,
                uploadTime = uploadTime,
                remoteVideoUrl = remoteVideoUrl,
                reviewStatus = reviewStatus,
            )
        }

        return if (items.isEmpty()) {
            PageState.NoMoreData
        } else {
            PageState.Success(
                MyListItems(items, csrfToken = csrfToken, maxPage = parseListMaxPage(parseBody))
            )
        }
    }

    private fun extractFormError(parseBody: Element): String? {
        val selectors = listOf(
            ".alert-danger",
            ".invalid-feedback",
            ".text-danger",
            ".help-block",
            ".error-message",
        )
        selectors.forEach { selector ->
            parseBody.select(selector)
                .map { it.text().trim() }
                .firstOrNull { it.isNotBlank() }
                ?.let { return it }
        }
        return null
    }


    fun playlists(body: String): PageState<Playlists> {
        val parseBody = Jsoup.parse(body).body()
        val csrfToken = parseBody.selectFirst("input[name=_token]")?.attr("value")
        val lists = parseBody.getElementsByClass("user-tab-item-wrapper")
        val playlists = mutableListOf<Playlists.Playlist>()
        lists.forEach {
            val listCode = it.selectFirst("a[class=video-link]")?.absUrl("href")?.substringAfter('=')
                .throwIfParseNull(Parser::playlists.name, "listCode")
            val listTitle = it.selectFirst("div[class=title]")?.ownText()
                .throwIfParseNull(Parser::playlists.name, "listTitle")
            val listTotal = it.selectFirst("div[class=stat-item]")?.text()
            val formatedTotal = listTotal?.filter { char -> char.isDigit() }?.toIntOrNull() ?: -1
            val coverUrl = it.select("img[class=main-thumb]").first()?.attr("src")
            playlists += Playlists.Playlist(
                listCode = listCode, title = listTitle, total = formatedTotal, coverUrl = coverUrl
            )
        }
        return PageState.Success(
            Playlists(
                playlists = playlists,
                csrfToken = csrfToken,
                maxPage = parseListMaxPage(parseBody),
            )
        )
    }

    @SuppressLint("BuildListAdds")
    fun comments(body: String): PageState<VideoComments> {
        val jsonObject = JSONObject(body)
        val commentBody = jsonObject.get("comments").toString()
        val parseBody = Jsoup.parse(commentBody).body()
        val csrfToken = parseBody.selectFirst("input[name=_token]")?.attr("value")
        val currentUserId = parseBody.selectFirst("input[name=comment-user-id]")?.attr("value")
        val commentList = mutableListOf<VideoComments.VideoComment>()
        val allCommentsClass = parseBody.getElementById("comment-start")

        // 2025-11 网站评论区改版：每条评论现在是一个完整的 div.comment-item-block
        // （带 data-comment-id 属性），不再是旧版「每条评论 4 个兄弟节点」的结构。
        // 旧逻辑 chunked(4) 会把 4 条评论并成 1 条（49 条只剩 13 条），
        // 且评论 id 取的是每组第一条的，导致 loadReplies 拉取的是错误评论的回复。
        val commentBlocks: List<Element> = allCommentsClass
            ?.getElementsByClass("comment-item-block")
            ?.takeIf { it.isNotEmpty() }
            // 兼容旧版架构：每 4 个兄弟节点为一条评论
            ?: buildList {
                allCommentsClass?.children()?.chunked(4)?.forEach { elements ->
                    add(Element("div").apply { appendChildren(elements) })
                }
            }

        commentBlocks.forEach { child: Element ->
            commentList.add(parseCommentBlock(child, Parser::comments.name))
        }
        // 2025-11 改版：评论分批加载，首屏响应尾部带 sentinel 分页信息
        val sentinel = parseBody.getElementById("comment-scroll-sentinel")
        val hasMoreComments = sentinel?.attr("data-has-more") == "1"
        val nextCommentOffset = sentinel?.attr("data-next-offset")?.toIntOrNull()
        Log.d("commentList", commentList.toString())
        Log.d("commentList", "first batch: ${commentList.size}, hasMore=$hasMoreComments, nextOffset=$nextCommentOffset")
        return PageState.Success(
            VideoComments(
                commentList,
                currentUserId,
                csrfToken,
                hasMoreComments,
                nextCommentOffset,
            )
        )
    }

    /**
     * 2025-11 改版：评论分批加载（每批 100 条）。
     * 首屏之后的请求为 loadComment?type=&id=&offset=，响应为
     * {items_html: "<div class=comment-item-block>…</div>…", has_more: bool, next_offset: int}。
     */
    fun commentsPage(body: String): PageState<VideoComments> {
        val jsonObject = JSONObject(body)
        val itemsHtml = jsonObject.optString("items_html")
        val hasMore = jsonObject.optBoolean("has_more", false)
        val nextOffset = jsonObject.optInt("next_offset", -1).takeIf { it >= 0 }
        val parseBody = Jsoup.parse(itemsHtml).body()
        val commentList = parseBody.getElementsByClass("comment-item-block")
            .map { parseCommentBlock(it, Parser::commentsPage.name) }
            .toMutableList()
        Log.d("commentList", "page: ${commentList.size}, hasMore=$hasMore, nextOffset=$nextOffset")
        return PageState.Success(
            VideoComments(
                commentList,
                hasMoreComments = hasMore,
                nextCommentOffset = nextOffset,
            )
        )
    }

    /**
     * 解析单个评论块 div.comment-item-block（新旧架构共用）。
     */
    private fun parseCommentBlock(child: Element, funcName: String): VideoComments.VideoComment {
        val avatarUrl = child.selectFirst("img")?.absUrl("src")
            .throwIfParseNull(funcName, "avatarUrl")
        val textClass = child.getElementsByClass("comment-index-text")
        val nameAndDateClass = textClass.firstOrNull()
        val username = nameAndDateClass?.selectFirst("a")?.ownText()?.trim()
            .throwIfParseNull(funcName, "username")
        val date = nameAndDateClass?.selectFirst("span")?.ownText()?.trim()
            .throwIfParseNull(funcName, "date")
        val content = textClass.getOrNull(1)?.text()
            .throwIfParseNull(funcName, "content")
        val hasMoreReplies = child.selectFirst("div[class^=load-replies-btn]") != null
        val thumbUp = child.getElementById("comment-like-form-wrapper")
            ?.select("span[style]")?.getOrNull(1)
            ?.text()?.toIntOrNull()
        val id = child.attr("data-comment-id").takeIf { it.isNotBlank() }
            ?: child.selectFirst("div[id^=reply-section-wrapper]")
                ?.id()?.substringAfterLast("-")

        val foreignId = child.getElementById("foreign_id")?.attr("value")
        val isPositive = child.getElementById("is_positive")?.attr("value")
        val commentLikesCount =
            child.selectFirst("input[name=comment-likes-count]")?.attr("value")
        val commentLikesSum = child.selectFirst("input[name=comment-likes-sum]")?.attr("value")
        val likeCommentStatus =
            child.selectFirst("input[name=like-comment-status]")?.attr("value")
        val unlikeCommentStatus =
            child.selectFirst("input[name=unlike-comment-status]")?.attr("value")

        val post = VideoComments.VideoComment.POST(
            foreignId.logIfParseNull(funcName, "foreignId", loginNeeded = true),
            isPositive == "1",
            commentLikesCount?.toIntOrNull().logIfParseNull(
                funcName,
                "commentLikesCount", loginNeeded = true
            ),
            commentLikesSum?.toIntOrNull().logIfParseNull(
                funcName,
                "commentLikesSum", loginNeeded = true
            ),
            likeCommentStatus == "1",
            unlikeCommentStatus == "1",
        )
        val regex = """\d+""".toRegex()
        val replyCountText = child.select("div.load-replies-btn").text()
        val replyCount = regex.find(replyCountText)?.value?.toInt()
        val reportableId = child.select("span.report-btn").first()?.attr("data-reportable-id")
        val reportableType = child.select("span.report-btn").first()?.attr("data-reportable-type")

        return VideoComments.VideoComment(
            avatar = avatarUrl, username = username, date = date,
            content = content, hasMoreReplies = hasMoreReplies, replyCount = replyCount,
            thumbUp = thumbUp.logIfParseNull(funcName, "thumbUp"),
            id = id.logIfParseNull(funcName, "id"),
            isChildComment = false, post = post,
            redirectUrl = "", reportableId = reportableId, reportableType = reportableType
        )
    }

    fun commentReply(body: String): PageState<VideoComments> {
        val jsonObject = JSONObject(body)
        val replyBody = jsonObject.get("replies").toString()
        val parseBody = Jsoup.parse(replyBody).body()
        val replyStart = parseBody.selectFirst("div[id^=reply-start]")
        val replyList = mutableListOf<VideoComments.VideoComment>()
        val allRepliesClass = replyStart?.children() ?: return PageState.Success(VideoComments(replyList))
        for (i in allRepliesClass.indices step 2) {
            val basicClass = allRepliesClass.getOrNull(i)
            val postClass = allRepliesClass.getOrNull(i + 1)
            if (basicClass == null || postClass == null) continue
            replyList.add(parseReplyPair(basicClass, postClass))
        }

        return PageState.Success(VideoComments(replyList))
    }

    /**
     * 解析一條回覆（「基本信息 + 點讚表單」成對節點），loadReplies 與 replyComment 響應共用。
     */
    private fun parseReplyPair(
        basicClass: Element,
        postClass: Element,
    ): VideoComments.VideoComment {
        val avatarUrl = basicClass.selectFirst("img")?.absUrl("src")
            .throwIfParseNull(Parser::commentReply.name, "avatarUrl")
        val textClass = basicClass.getElementsByClass("comment-index-text")
        val nameAndDateClass = textClass.firstOrNull()
        val username = nameAndDateClass?.selectFirst("a")?.ownText()?.trim()
            .throwIfParseNull(Parser::commentReply.name, "name")
        val date = nameAndDateClass?.selectFirst("span")?.ownText()?.trim()
            .throwIfParseNull(Parser::commentReply.name, "date")
        val content = textClass.getOrNull(1)?.text()
            .throwIfParseNull(Parser::commentReply.name, "content")
        val thumbUp = postClass
            .select("span[style]").getOrNull(1)
            ?.text()?.toIntOrNull()

        val foreignId = postClass.getElementById("foreign_id")?.attr("value")
        val isPositive = postClass.getElementById("is_positive")?.attr("value")
        val commentLikesCount =
            postClass.selectFirst("input[name=comment-likes-count]")?.attr("value")
        val commentLikesSum =
            postClass.selectFirst("input[name=comment-likes-sum]")?.attr("value")
        val likeCommentStatus =
            postClass.selectFirst("input[name=like-comment-status]")?.attr("value")
        val unlikeCommentStatus =
            postClass.selectFirst("input[name=unlike-comment-status]")?.attr("value")
        val post = VideoComments.VideoComment.POST(
            foreignId.logIfParseNull(
                Parser::commentReply.name,
                "foreignId",
                loginNeeded = true
            ),
            isPositive == "1",
            commentLikesCount?.toIntOrNull().logIfParseNull(
                Parser::commentReply.name,
                "commentLikesCount", loginNeeded = true
            ),
            commentLikesSum?.toIntOrNull().logIfParseNull(
                Parser::commentReply.name,
                "commentLikesSum", loginNeeded = true
            ),
            likeCommentStatus == "1",
            unlikeCommentStatus == "1",
        )
        val reportableId = basicClass.select("span.report-btn").first()?.attr("data-reportable-id")
        val reportableType = basicClass.select("span.report-btn").first()?.attr("data-reportable-type")
        return VideoComments.VideoComment(
            avatar = avatarUrl, username = username, date = date,
            content = content,
            thumbUp = thumbUp.logIfParseNull(Parser::commentReply.name, "thumbUp"),
            id = null,
            isChildComment = true, post = post, reportableId = reportableId,
            reportableType = reportableType, redirectUrl = ""
        )
    }

    /**
     * 2025-11 改版後 createComment 響應：
     * {single_video_comment: "<div class=comment-item-block>…</div>", comment_count: N}
     * 網頁前端將新評論本地插入列表頂部並更新 tab 計數，不重新拉取列表。
     */
    fun postCommentResponse(body: String): PageState<PostCommentResult> {
        return runCatching {
            val jsonObject = JSONObject(body)
            val count = jsonObject.optInt("comment_count", -1).takeIf { it >= 0 }
            val comment = Jsoup.parse(jsonObject.optString("single_video_comment")).body()
                .selectFirst(".comment-item-block")
                ?.let { parseCommentBlock(it, "postCommentResponse") }
            PageState.Success(PostCommentResult(comment = comment, commentCount = count))
        }.getOrElse {
            // HTTP 已成功；響應結構變化時不視為發送失敗，comment 為 null 由上層退回刷新
            Log.e("Parse::postCommentResponse", "parse failed: ${it.message}")
            PageState.Success(PostCommentResult())
        }
    }

    /**
     * 2025-11 改版後 replyComment 響應：
     * {comment_id: "父評論id", single_video_comment: "<成對回覆節點>…"}
     */
    fun postReplyResponse(body: String): PageState<PostCommentResult> {
        return runCatching {
            val jsonObject = JSONObject(body)
            val parentId = jsonObject.optString("comment_id").takeIf { it.isNotBlank() }
            val replyBody = Jsoup.parse(jsonObject.optString("single_video_comment")).body()
            // 新回覆與 loadReplies 相同，是「基本信息 + 點讚表單」成對節點
            val basicClass = replyBody.children().firstOrNull()
            val postClass = replyBody.children().getOrNull(1)
            val reply = if (basicClass != null && postClass != null) {
                runCatching { parseReplyPair(basicClass, postClass) }.getOrNull()
            } else {
                null
            }
            PageState.Success(PostCommentResult(comment = reply, parentCommentId = parentId))
        }.getOrElse {
            Log.e("Parse::postReplyResponse", "parse failed: ${it.message}")
            PageState.Success(PostCommentResult())
        }
    }

    fun reportCommentResponse(body: String): PageState<String> {
        // 暂时无法判断是否举报成功
        return PageState.Success("已成功檢舉該則評論，我們會儘快處理您的檢舉。")
//        return if (body.contains("已成功檢舉該則評論")) {
//            PageState.Success("已成功檢舉該則評論，我們會儘快處理您的檢舉。")
//        } else {
//            val doc = Jsoup.parse(body)
//            val msg = doc.select("#error").text()
//            if (msg.contains("已成功檢舉")) {
//                PageState.Success(msg)
//            } else {
//                PageState.Error(Throwable("举报失败或未检测到成功提示"))
//            }
//        }
    }

    fun getMySubscriptions(body: String): PageState<MySubscriptions> {
        val parseBody = Jsoup.parse(body).body()
        val maxPage = parseMaxPage(parseBody)
        Log.i("getMySubscriptions", "MaxPageList=$maxPage")
        val subscriptionsRoot = parseBody.selectFirst("div.subscriptions-nav")
            ?: return PageState.Error(IllegalStateException("找不到 subscriptions-nav"))
        val subscriptionsVideosRoot = parseBody.selectFirst("div.content-padding-new")
            ?: return PageState.Error(IllegalStateException("找不到 subscriptionsVideosRoot"))

        // 解析订阅作者
        val artists = subscriptionsRoot.select("div.subscriptions-artist-card").mapNotNull { card ->
            try {
                val imgs = card.select("img")
                val avatarSrc = imgs.getOrNull(1)?.absUrl("src") ?: return@mapNotNull null
                val artistName = card.selectFirst("div.card-mobile-title")?.text()?.trim()
                    ?: return@mapNotNull null

                SubscriptionItem(
                    artistName = artistName,
                    avatar = avatarSrc
                )
            } catch (_: Exception) {
                null
            }
        }

        // 解析订阅视频
        val videos = subscriptionsVideosRoot.select("div[class^=video-item-container]")
            .mapNotNull { videoCard ->
                try {
                    val link =
                        videoCard.selectFirst("a[class^=video-link]")?.absUrl("href") ?: return@mapNotNull null
                    val videoCode = Regex("""watch\?v=(\d+)""").find(link)?.groupValues?.get(1)
                        ?: return@mapNotNull null
                    val coverUrl = videoCard.select("img[class^=main-thumb]").getOrNull(0)?.absUrl("src") ?: return@mapNotNull null
                    val title = videoCard.attr("title").trim()
                    val durationAndViews = videoCard.select("div[class^=thumb-container]")
                    val duration = durationAndViews.select("div[class^=duration]").text()
                    val views = durationAndViews.select("div[class^=stat-item]").getOrNull(1)?.text()
                    val subtitleElement = videoCard.selectFirst("div.subtitle")
                    val artistAndUploadTime = subtitleElement?.text()?.trim().orEmpty()
                    var artist = ""
                    var uploadTime = ""
                    if (artistAndUploadTime.contains("•")) {
                        val parts = artistAndUploadTime.split("•").map { it.trim() }
                        artist = parts.getOrNull(0).orEmpty()
                        uploadTime = parts.getOrNull(1).orEmpty()
                    } else {
                        artist = subtitleElement?.selectFirst("a")?.text()?.trim().orEmpty()
                        uploadTime = subtitleElement?.selectFirst("span.subtitle-time, span")?.text()?.trim().orEmpty()
                    }
                    val infoBoxes = videoCard.selectFirst(".stats-container .stat-item")
                    val reviews = infoBoxes?.ownText()?.trim() ?: ""

                    SubscriptionVideosItem(
                        title = title,
                        coverUrl = coverUrl,
                        videoCode = videoCode,
                        duration = duration,
                        views = views,
                        reviews = reviews,
                        currentArtist = artist,
                        uploadTime = uploadTime
                    )
                } catch (_: Exception) {
                    null
                }
            }

        return PageState.Success(
            MySubscriptions(
                subscriptions = artists,
                subscriptionsVideos = videos,
                maxPage = maxPage
            )
        )
    }

    private fun parseMaxPage(parseBody: Element): Int {
        return parseBody
            .select("ul.pagination")
            .lastOrNull()
            ?.select("a.page-link[href]")
            ?.mapNotNull {
                Regex("""[?&]page=(\d+)""").find(it.attr("href"))?.groupValues?.get(1)?.toIntOrNull()
            }
            ?.maxOrNull() ?: 1
    }

    /**
     * 搜索页没有静态的分页列表，总页数藏在「跳到指定页」的表单里：
     * <input id="skip-page-input" oninput="validateNumberInput(this, 1, 232)" .../>
     */
    private fun parseSearchMaxPage(parseBody: Element): Int {
        val input = parseBody.selectFirst("input#skip-page-input") ?: return 1
        return Regex("""validateNumberInput\(this,\s*\d+,\s*(\d+)\)""")
            .find(input.attr("oninput"))
            ?.groupValues?.get(1)
            ?.toIntOrNull()
            ?: 1
    }

    /**
     * 列表页（我的清单、历史、创作者中心等）的总页数：优先尝试「跳到指定页」表单，
     * 否则回退到订阅页使用的 ul.pagination 结构。
     */
    private fun parseListMaxPage(parseBody: Element): Int {
        val searchMax = parseSearchMaxPage(parseBody)
        if (searchMax > 1) return searchMax
        return parseMaxPage(parseBody)
    }

    /**
     * 這個網站的網頁結構真的很奇怪，所以我寫了一個 forEachStep2 來處理
     */
    private inline fun Elements.forEachStep2(action: (Element) -> Unit) {
        for (i in indices step 2) {
            action(get(i))
        }
    }

    /**
     * 得到 Element 的 child，如果 index 超出範圍，就返回 null
     */
    private fun Element.childOrNull(index: Int): Element? {
        return try {
            child(index)
        } catch (_: IndexOutOfBoundsException) {
            null
        }
    }

    /**
     * 基本都是必需的參數，所以如果是 null，就直接丟出 [ParseException]
     *
     * @param funcName 這個參數是在哪個函數中被使用的
     * @param varName 這個參數的名稱
     * @return 如果 [this] 不是 null，就回傳 [this]
     * @throws ParseException 如果 [this] 是 null，就丟出 [ParseException]
     */
    private fun <T> T?.throwIfParseNull(funcName: String, varName: String): T = this
        ?: throw ParseException(funcName, varName)

    /**
     * 如果 [this] 是 null，就在 logcat 中顯示訊息
     *
     * @param funcName 這個參數是在哪個函數中被使用的
     * @param varName 這個參數的名稱
     * @return 回傳 [this]
     */
    private fun <T> T?.logIfParseNull(
        funcName: String, varName: String, loginNeeded: Boolean = false,
    ): T? = also {
        if (it == null) {
            if (loginNeeded) {
                if (isAlreadyLogin) {
                    Log.d("Parse::$funcName", "[$varName] is null. 而且處於登入狀態，這有點不正常")
                }
            } else {
                Log.d("Parse::$funcName", "[$varName] is null. 這有點不正常")
            }
        }
    }
}
