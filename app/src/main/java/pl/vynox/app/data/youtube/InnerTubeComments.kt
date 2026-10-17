package pl.vynox.app.data.youtube

import com.grack.nanojson.JsonParser
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.put
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.services.youtube.YoutubeDescriptionHelper
import pl.vynox.app.core.array
import pl.vynox.app.core.at
import pl.vynox.app.core.findAll
import pl.vynox.app.core.string
import pl.vynox.app.data.innertube.countOf
import pl.vynox.app.data.innertube.text
import pl.vynox.app.data.innertube.timeAgo
import pl.vynox.app.domain.model.Comment
import pl.vynox.app.domain.model.CommentSort
import pl.vynox.app.domain.model.CommentsPage
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.repository.CommentsSource
import javax.inject.Inject

// Menu sortowania komentarzy na YouTube: najpierw „Najlepsze”, potem „Najnowsze”
private const val NEWEST_SORT_INDEX = 1

/**
 * Komentarze prosto z InnerTube (klient WEB, jak w NewPipe). NewPipe Extractor v0.26.5 nie widzi
 * avatarów autorów po zmianie formatu YouTube, więc czytamy odpowiedź sami: komentarze są w
 * `frameworkUpdates` jako encje, a lista wątków tylko wskazuje na nie kluczami.
 */
class InnerTubeCommentsSource @Inject constructor(private val newPipe: NewPipeService) : CommentsSource {

    override suspend fun comments(videoId: String, sort: CommentSort, page: PageToken?): Result<CommentsPage> = newPipe.call {
        if (page != null) return@call CommentsPage(parseCommentsPage(next(page)))
        val token = parseCommentsToken(postWebInnerTube("next") { put("videoId", videoId) })
            ?: return@call CommentsPage(Paged(emptyList(), null), disabled = true)
        val top = next(token)
        val count = parseCommentsCount(top)
        val first = if (sort == CommentSort.TOP) {
            top
        } else {
            next(parseNewestCommentsToken(top) ?: throw ContentNotAvailableException("No comment sort menu"))
        }
        CommentsPage(parseCommentsPage(first), count = count)
    }

    override suspend fun replies(videoId: String, page: PageToken): Result<Paged<Comment>> = newPipe.call {
        parseCommentsPage(next(page))
    }

    private fun next(page: PageToken) = next(page.value as String)

    private fun next(continuation: String) = postWebInnerTube("next") { put("continuation", continuation) }
}

/** Token pierwszej strony komentarzy z odpowiedzi `next` na film; null, gdy komentarze są wyłączone. */
internal fun parseCommentsToken(json: JsonElement): String? = json.findAll("itemSectionRenderer")
    .firstOrNull { it.at("targetId").string() == "comments-section" }
    ?.at("contents").array()
    .firstNotNullOfOrNull { it.at("continuationItemRenderer").continuationToken() }

/** Token „Najnowsze” z menu sortowania w nagłówku pierwszej strony komentarzy. */
internal fun parseNewestCommentsToken(json: JsonElement): String? = json.findAll("sortFilterSubMenuRenderer")
    .firstNotNullOfOrNull { menu ->
        menu.at("subMenuItems").array().getOrNull(NEWEST_SORT_INDEX)
            ?.at("serviceEndpoint", "continuationCommand", "token").string()
    }

/** Liczba komentarzy z nagłówka („2,459,957 Comments”). */
internal fun parseCommentsCount(json: JsonElement): Long? =
    json.findAll("commentsHeaderRenderer").firstOrNull()?.at("countText").text()?.let(::countOf)

/** Strona komentarzy albo odpowiedzi: wątki (lub same komentarze) i token następnej strony. */
internal fun parseCommentsPage(json: JsonElement): Paged<Comment> {
    val entities = json.at("frameworkUpdates", "entityBatchUpdate", "mutations").array()
        .associate { it.at("entityKey").string() to it.at("payload") }
    val items = json.at("onResponseReceivedEndpoints").array().flatMap { endpoint ->
        (endpoint as? JsonObject)?.values?.flatMap { it.at("continuationItems").array() }.orEmpty()
    }
    val comments = items.mapNotNull { item ->
        val thread = item.at("commentThreadRenderer")
        val model = thread?.at("commentViewModel", "commentViewModel") ?: item.at("commentViewModel") ?: return@mapNotNull null
        val replies = thread.at("replies", "commentRepliesRenderer", "contents").array()
            .firstNotNullOfOrNull { it.at("continuationItemRenderer").continuationToken() }
        commentOf(model, entities, replies)
    }
    val next = items.firstNotNullOfOrNull { it.at("continuationItemRenderer").continuationToken() }
    return Paged(comments, next?.let(::PageToken))
}

private fun commentOf(model: JsonElement, entities: Map<String?, JsonElement?>, replies: String?): Comment? {
    val entity = entities[model.at("commentKey").string()].at("commentEntityPayload") ?: return null
    val toolbarState = entities[model.at("toolbarStateKey").string()].at("engagementToolbarStateEntityPayload")
    val properties = entity.at("properties")
    val author = entity.at("author")
    val published = properties.at("publishedTime").string()
    val replyCount = entity.at("toolbar", "replyCount").string()?.let(::countOf)?.toInt() ?: 0
    return Comment(
        id = properties.at("commentId").string() ?: model.at("commentId").string().orEmpty(),
        authorName = author.at("displayName").string().orEmpty(),
        authorAvatarUrl = author.at("avatarThumbnailUrl").string(),
        authorChannelId = author.at("channelId").string(),
        // Tekst z linkami i znacznikami czasu zamienia na HTML ten sam kod, co opisy filmów w NewPipe
        text = YoutubeDescriptionHelper.attributedDescriptionToHtml(JsonParser.`object`().from(properties.at("content").toString())).orEmpty(),
        likeCount = entity.at("toolbar", "likeCountNotliked").string()?.let(::countOf),
        publishedAt = published?.let(::timeAgo),
        // „6 years ago (edited)”: dopisek o edycji pokazujemy osobno
        publishedText = published?.substringBefore(" (")?.trim(),
        isPinned = model.at("pinnedText") != null,
        isHearted = toolbarState.at("heartState").string() == "TOOLBAR_HEART_STATE_HEARTED",
        isByChannelOwner = (author.at("isCreator") as? JsonPrimitive)?.booleanOrNull == true,
        isEdited = published?.let { "(" in it && it.endsWith(")") } == true,
        replyCount = replyCount,
        replies = replies?.takeIf { replyCount > 0 }?.let(::PageToken),
    )
}

// Kolejna strona listy (`continuationEndpoint`) albo przycisk „Pokaż więcej odpowiedzi”
private fun JsonElement?.continuationToken(): String? =
    at("continuationEndpoint", "continuationCommand", "token").string()
        ?: at("button", "buttonRenderer", "command", "continuationCommand", "token").string()
