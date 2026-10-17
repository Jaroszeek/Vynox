package pl.vynox.app.data.youtube

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Fragmenty prawdziwych odpowiedzi `next` (2026-10), bez pól, których parser nie czyta
class CommentsTest {

    private fun entities(vararg payloads: String) =
        """"frameworkUpdates":{"entityBatchUpdate":{"mutations":[${payloads.joinToString(",")}]}}"""

    private fun comment(key: String, id: String, text: String, published: String, likes: String, replies: String, creator: Boolean = false) =
        """{"entityKey":"$key","payload":{"commentEntityPayload":{"key":"$key",
          "properties":{"commentId":"$id","content":{"content":"$text"},"publishedTime":"$published","replyLevel":0},
          "author":{"channelId":"UC$id","displayName":"@$id","avatarThumbnailUrl":"https://yt3.ggpht.com/$id=s88","isCreator":$creator},
          "toolbar":{"likeCountNotliked":"$likes","replyCount":"$replies"}}}}"""

    private fun toolbar(key: String, heart: String) =
        """{"entityKey":"$key","payload":{"engagementToolbarStateEntityPayload":{"key":"$key","heartState":"$heart"}}}"""

    private val threadsPage = Json.parseToJsonElement(
        """
        {"onResponseReceivedEndpoints":[
          {"reloadContinuationItemsCommand":{"targetId":"comments-section","continuationItems":[
            {"commentsHeaderRenderer":{"countText":{"runs":[{"text":"2,459,957"},{"text":" Comments"}]},
              "sortMenu":{"sortFilterSubMenuRenderer":{"subMenuItems":[
                {"title":"Top","serviceEndpoint":{"continuationCommand":{"token":"top"}}},
                {"title":"Newest","serviceEndpoint":{"continuationCommand":{"token":"newest"}}}]}}}}]}},
          {"reloadContinuationItemsCommand":{"targetId":"comments-section","continuationItems":[
            {"commentThreadRenderer":{
              "replies":{"commentRepliesRenderer":{"contents":[{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"replies-a"}}}}]}},
              "commentViewModel":{"commentViewModel":{"commentKey":"ka","toolbarStateKey":"ta","commentId":"a","pinnedText":"Pinned by @RickAstleyYT"}}}},
            {"commentThreadRenderer":{
              "commentViewModel":{"commentViewModel":{"commentKey":"kb","toolbarStateKey":"tb","commentId":"b"}}}},
            {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"page-2"}}}}]}}],
         ${entities(
            comment("ka", "a", "Never gonna give you up", "6 years ago (edited)", "291k", "682", creator = true),
            toolbar("ta", "TOOLBAR_HEART_STATE_HEARTED"),
            comment("kb", "b", "Classic", "2 months ago", "", ""),
            toolbar("tb", "TOOLBAR_HEART_STATE_UNHEARTED"),
        )}}
        """,
    )

    @Test
    fun threadsBecomeCommentsWithAvatarsAndReplies() {
        val page = parseCommentsPage(threadsPage)
        assertEquals(listOf("a", "b"), page.items.map { it.id })
        assertEquals("page-2", page.next?.value)

        val first = page.items[0]
        assertEquals("https://yt3.ggpht.com/a=s88", first.authorAvatarUrl)
        assertEquals("UCa", first.authorChannelId)
        assertEquals(291_000L, first.likeCount)
        assertEquals(682, first.replyCount)
        assertEquals("replies-a", first.replies?.value)
        assertEquals("6 years ago", first.publishedText)
        assertTrue(first.isPinned && first.isHearted && first.isEdited && first.isByChannelOwner)
        assertTrue(first.text.contains("Never gonna give you up"))

        val second = page.items[1]
        assertNull(second.likeCount)
        assertEquals(0, second.replyCount)
        assertNull(second.replies)
        assertFalse(second.isPinned || second.isHearted || second.isEdited || second.isByChannelOwner)
    }

    @Test
    fun headerGivesCountAndNewestSort() {
        assertEquals(2_459_957L, parseCommentsCount(threadsPage))
        assertEquals("newest", parseNewestCommentsToken(threadsPage))
        assertNull(parseNewestCommentsToken(Json.parseToJsonElement("""{"onResponseReceivedEndpoints":[]}""")))
    }

    @Test
    fun repliesPageReadsShowMoreButton() {
        val json = Json.parseToJsonElement(
            """
            {"onResponseReceivedEndpoints":[{"appendContinuationItemsAction":{"targetId":"comment-replies-item-a","continuationItems":[
              {"commentViewModel":{"commentKey":"kr","toolbarStateKey":"tr","commentId":"a.r1"}},
              {"continuationItemRenderer":{"button":{"buttonRenderer":{"command":{"continuationCommand":{"token":"more-replies"}}}}}}]}}],
             ${entities(comment("kr", "a.r1", "Reply", "1 day ago", "3", ""))}}
            """,
        )
        val page = parseCommentsPage(json)
        assertEquals(listOf("a.r1"), page.items.map { it.id })
        assertEquals("more-replies", page.next?.value)
    }

    @Test
    fun linksInTextBecomeHtmlAnchors() {
        val json = Json.parseToJsonElement(
            """
            {"onResponseReceivedEndpoints":[{"appendContinuationItemsAction":{"continuationItems":[
              {"commentViewModel":{"commentKey":"k","toolbarStateKey":"t","commentId":"c"}}]}}],
             "frameworkUpdates":{"entityBatchUpdate":{"mutations":[{"entityKey":"k","payload":{"commentEntityPayload":{
               "properties":{"commentId":"c","publishedTime":"1 day ago","content":{"content":"Best part 1:02 <3",
                 "commandRuns":[{"startIndex":10,"length":4,"onTap":{"innertubeCommand":{
                   "commandMetadata":{"webCommandMetadata":{"url":"/watch?v=dQw4w9WgXcQ&t=62s"}},
                   "watchEndpoint":{"videoId":"dQw4w9WgXcQ","startTimeSeconds":62}}}}]}},
               "author":{"displayName":"@c"},"toolbar":{}}}}]}}}
            """,
        )
        val text = parseCommentsPage(json).items.single().text
        assertTrue(text, text.contains("<a href=\"https://www.youtube.com/watch?v=dQw4w9WgXcQ&amp;t=62"))
        assertTrue(text, text.contains("&lt;3"))
    }

    @Test
    fun commentsTokenComesFromCommentsSection() {
        val watch = Json.parseToJsonElement(
            """
            {"contents":{"twoColumnWatchNextResults":{"results":{"results":{"contents":[
              {"itemSectionRenderer":{"sectionIdentifier":"related","contents":[
                {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"related"}}}}]}},
              {"itemSectionRenderer":{"targetId":"comments-section","contents":[
                {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"comments"}}}}]}}
            ]}}}}}
            """,
        )
        assertEquals("comments", parseCommentsToken(watch))
    }

    @Test
    fun turnedOffCommentsHaveNoToken() {
        val watch = Json.parseToJsonElement(
            """
            {"contents":{"twoColumnWatchNextResults":{"results":{"results":{"contents":[
              {"itemSectionRenderer":{"sectionIdentifier":"comment-item-section","contents":[
                {"messageRenderer":{"text":{"runs":[{"text":"Comments are turned off. "}]}}}]}}
            ]}}}}}
            """,
        )
        assertNull(parseCommentsToken(watch))
    }
}
