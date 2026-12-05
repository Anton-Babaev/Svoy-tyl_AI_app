package ru.svoytil.agent.data

import com.google.gson.annotations.SerializedName
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

// ---------------------------------------------------------------------------
// DTO (соответствуют Pydantic-схемам бэкенда)
// ---------------------------------------------------------------------------
data class DeviceRegisterRequest(
    @SerializedName("name") val name: String,
    @SerializedName("registration_code") val registrationCode: String,
)

data class DeviceDto(
    @SerializedName("id") val id: Long,
    @SerializedName("name") val name: String,
    @SerializedName("enabled") val enabled: Boolean,
    @SerializedName("created_at") val createdAt: String?,
    @SerializedName("last_seen_at") val lastSeenAt: String?,
)

data class TokenResponse(
    @SerializedName("device") val device: DeviceDto,
    @SerializedName("token") val token: String,
)

data class CalendarEventDto(
    @SerializedName("id") val id: Long,
    @SerializedName("kind") val kind: String,
    @SerializedName("title") val title: String,
    @SerializedName("description") val description: String?,
    @SerializedName("start_at") val startAt: String,
    @SerializedName("end_at") val endAt: String?,
    @SerializedName("all_day") val allDay: Boolean,
    @SerializedName("location") val location: String?,
    @SerializedName("importance") val importance: String?,
    @SerializedName("remind_minutes_before") val remindMinutesBefore: Int?,
)

data class CalendarEventCreateRequest(
    @SerializedName("kind") val kind: String = "reminder",
    @SerializedName("title") val title: String,
    @SerializedName("start_at") val startAt: String,
    @SerializedName("description") val description: String? = null,
    @SerializedName("end_at") val endAt: String? = null,
    @SerializedName("all_day") val allDay: Boolean = false,
    @SerializedName("location") val location: String? = null,
    @SerializedName("importance") val importance: String = "high",
    @SerializedName("recurring") val recurring: String = "none",
    @SerializedName("remind_minutes_before") val remindMinutesBefore: Int? = null,
)

data class CalendarEventUpdateRequest(
    @SerializedName("title") val title: String? = null,
    @SerializedName("start_at") val startAt: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("location") val location: String? = null,
    @SerializedName("importance") val importance: String? = null,
)

data class SearchResultDto(
    @SerializedName("type") val type: String,
    @SerializedName("id") val id: Long,
    @SerializedName("title") val title: String,
    @SerializedName("subtitle") val subtitle: String?,
    @SerializedName("kind") val kind: String?,
)

data class PersonDto(
    @SerializedName("id") val id: Long,
    @SerializedName("name") val name: String,
    @SerializedName("phone") val phone: String?,
    @SerializedName("photo_path") val photoPath: String?,
    @SerializedName("position") val position: String?,
    @SerializedName("interests") val interests: String?,
    @SerializedName("agreements") val agreements: String?,
)

data class PersonCreateRequest(
    @SerializedName("name") val name: String,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("position") val position: String? = null,
    @SerializedName("interests") val interests: String? = null,
    @SerializedName("agreements") val agreements: String? = null,
)

data class PersonUpdateRequest(
    @SerializedName("name") val name: String? = null,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("position") val position: String? = null,
    @SerializedName("interests") val interests: String? = null,
    @SerializedName("agreements") val agreements: String? = null,
)

data class DueAckRequest(
    @SerializedName("event_ids") val eventIds: List<Long>,
)

data class SiteEventDto(
    @SerializedName("id") val id: Long,
    @SerializedName("title") val title: String,
    @SerializedName("description") val description: String?,
    @SerializedName("start_date") val startDate: String?,
    @SerializedName("end_date") val endDate: String?,
    @SerializedName("location") val location: String?,
)

data class AgentCommandRequest(
    @SerializedName("transcript") val transcript: String,
)

data class AgentActionDto(
    @SerializedName("tool") val tool: String?,
    @SerializedName("result") val result: Map<String, Any?>?,
)

data class AgentCommandResponse(
    @SerializedName("command_id") val commandId: Long?,
    @SerializedName("reply") val reply: String?,
    @SerializedName("status") val status: String?,
    @SerializedName("actions") val actions: List<AgentActionDto>?,
)

data class ContactBackupRequest(
    @SerializedName("contacts") val contacts: List<Map<String, Any?>>,
    @SerializedName("source") val source: String = "android",
)

data class NewsDto(
    @SerializedName("id") val id: Long,
    @SerializedName("title") val title: String,
    @SerializedName("short_text") val shortText: String?,
    @SerializedName("body") val body: String,
    @SerializedName("link") val link: String?,
    @SerializedName("rutube_iframe") val rutubeIframe: String?,
    @SerializedName("status") val status: String,
    @SerializedName("targets") val targets: List<String>?,
    @SerializedName("published_targets") val publishedTargets: Map<String, Any?>?,
    @SerializedName("created_at") val createdAt: String?,
)

data class NewsUpdateRequest(
    @SerializedName("title") val title: String? = null,
    @SerializedName("short_text") val shortText: String? = null,
    @SerializedName("body") val body: String? = null,
    @SerializedName("link") val link: String? = null,
    @SerializedName("rutube_iframe") val rutubeIframe: String? = null,
)

data class NewsImageDto(
    @SerializedName("id") val id: Long,
    @SerializedName("file_path") val filePath: String,
    @SerializedName("is_cover") val isCover: Boolean,
    @SerializedName("order") val order: Int,
)

data class NewsCreateRequest(
    @SerializedName("title") val title: String,
    @SerializedName("short_text") val shortText: String?,
    @SerializedName("body") val body: String,
    @SerializedName("link") val link: String?,
    @SerializedName("rutube_iframe") val rutubeIframe: String?,
    @SerializedName("targets") val targets: List<String> = listOf("site"),
)

data class ContentDraftCreateRequest(
    @SerializedName("content_type") val contentType: String,
    @SerializedName("title") val title: String,
    @SerializedName("payload") val payload: Map<String, Any?>,
)

data class ContentDraftUpdateRequest(
    @SerializedName("title") val title: String? = null,
    @SerializedName("payload") val payload: Map<String, Any?>? = null,
)

data class TranscribeResponse(
    @SerializedName("text") val text: String?,
)

data class AssistantGreetResponse(
    @SerializedName("text") val text: String?,
    @SerializedName("audio") val audio: String?,
)

data class AssistantChatRequest(
    @SerializedName("text") val text: String,
)

data class AssistantChatResponse(
    @SerializedName("text") val text: String?,
    @SerializedName("audio") val audio: String?,
    @SerializedName("call_phone") val callPhone: String?,
    @SerializedName("call_name") val callName: String?,
    @SerializedName("open_app") val openApp: Boolean?,
    @SerializedName("presentation_slides") val presentationSlides: List<String>?,
    @SerializedName("presentation_authors") val presentationAuthors: String?,
)

data class NarrateRequest(
    @SerializedName("text") val text: String,
    @SerializedName("authors") val authors: String? = null,
)

data class NarrateResponse(
    @SerializedName("text") val text: String?,
    @SerializedName("audio") val audio: String?,
)

data class TtsRequest(
    @SerializedName("text") val text: String,
)

data class DocumentDto(
    @SerializedName("id") val id: Long,
    @SerializedName("filename") val filename: String?,
    @SerializedName("mime_type") val mimeType: String?,
    @SerializedName("size_bytes") val sizeBytes: Int?,
)

data class FeatureRequestDto(
    @SerializedName("id") val id: Long,
    @SerializedName("category") val category: String?,
    @SerializedName("title") val title: String?,
    @SerializedName("description") val description: String?,
    @SerializedName("priority") val priority: String?,
    @SerializedName("status") val status: String?,
)

data class FeatureRequestIn(
    @SerializedName("category") val category: String,
    @SerializedName("title") val title: String,
    @SerializedName("description") val description: String,
    @SerializedName("priority") val priority: String,
)

data class ContentDraftDto(
    @SerializedName("id") val id: Long,
    @SerializedName("content_type") val contentType: String?,
    @SerializedName("title") val title: String?,
    @SerializedName("payload") val payload: Map<String, Any?>?,
    @SerializedName("status") val status: String?,
)

data class AppVersionDto(
    @SerializedName("version_code") val versionCode: Int,
    @SerializedName("version_name") val versionName: String?,
    @SerializedName("apk_url") val apkUrl: String?,
    @SerializedName("apk_sha256") val apkSha256: String?,
)

// ---------------------------------------------------------------------------
// Retrofit API
// ---------------------------------------------------------------------------
interface AgentApi {

    @POST("auth/register")
    suspend fun register(@Body body: DeviceRegisterRequest): TokenResponse

    @GET("auth/me")
    suspend fun me(): DeviceDto

    @POST("agent/command")
    suspend fun command(@Body body: AgentCommandRequest): AgentCommandResponse

    @GET("calendar/upcoming")
    suspend fun upcoming(@Query("period") period: String = "week"): List<CalendarEventDto>

    @GET("search")
    suspend fun search(@Query("q") q: String): List<SearchResultDto>

    @GET("people")
    suspend fun people(): List<PersonDto>

    @POST("people")
    suspend fun createPerson(@Body body: PersonCreateRequest): PersonDto

    @PATCH("people/{id}")
    suspend fun updatePerson(@Path("id") id: Long, @Body body: PersonUpdateRequest): PersonDto

    @DELETE("people/{id}")
    suspend fun deletePerson(@Path("id") id: Long): Response<Unit>

    @Multipart
    @POST("people/{id}/photo")
    suspend fun uploadPersonPhoto(
        @Path("id") id: Long,
        @Part file: MultipartBody.Part,
    ): PersonDto

    @Multipart
    @POST("transcribe")
    suspend fun transcribe(@Part file: MultipartBody.Part): TranscribeResponse

    @GET("assistant/greet")
    suspend fun assistantGreet(@Query("jokes") jokes: Boolean = true): AssistantGreetResponse

    @POST("assistant/chat")
    suspend fun assistantChat(@Body body: AssistantChatRequest): AssistantChatResponse

    @POST("assistant/tts")
    suspend fun assistantTts(@Body body: TtsRequest): ResponseBody

    @POST("assistant/narrate")
    suspend fun assistantNarrate(@Body body: NarrateRequest): NarrateResponse

    @POST("assistant/reset")
    suspend fun assistantReset(): Response<Unit>

    @Multipart
    @POST("documents")
    suspend fun uploadDocument(@Part file: MultipartBody.Part): DocumentDto

    @GET("documents")
    suspend fun documents(): List<DocumentDto>

    @GET("documents/{id}")
    suspend fun downloadDocument(@Path("id") id: Long): ResponseBody

    @DELETE("documents/{id}")
    suspend fun deleteDocument(@Path("id") id: Long): Response<Unit>

    @POST("features")
    suspend fun createFeature(@Body body: FeatureRequestIn): FeatureRequestDto

    @GET("features")
    suspend fun listFeatures(): List<FeatureRequestDto>

    @DELETE("features/{id}")
    suspend fun deleteFeature(@Path("id") id: Long): Response<Unit>

    @GET("calendar/site")
    suspend fun siteEvents(): List<SiteEventDto>

    @GET("calendar")
    suspend fun calendarRange(
        @Query("start") start: String,
        @Query("end") end: String,
    ): List<CalendarEventDto>

    @GET("calendar/due")
    suspend fun dueReminders(): List<CalendarEventDto>

    @POST("calendar/due/ack")
    suspend fun ackDueReminders(@Body body: DueAckRequest): List<CalendarEventDto>

    @POST("calendar")
    suspend fun createEvent(@Body body: CalendarEventCreateRequest): CalendarEventDto

    @PATCH("calendar/{id}")
    suspend fun updateEvent(@Path("id") id: Long, @Body body: CalendarEventUpdateRequest): CalendarEventDto

    @GET("calendar/{id}")
    suspend fun getEvent(@Path("id") id: Long): CalendarEventDto

    @DELETE("calendar/{id}")
    suspend fun deleteEvent(@Path("id") id: Long): Response<Unit>

    @POST("contacts/backup")
    suspend fun backupContacts(@Body body: ContactBackupRequest): Any

    @GET("news/pending")
    suspend fun pendingNews(): List<NewsDto>

    @GET("news/attention")
    suspend fun attentionNews(): List<NewsDto>

    @POST("news/{id}/retry")
    suspend fun retryNews(@Path("id") id: Long): NewsDto

    @DELETE("news/{id}")
    suspend fun deleteNews(@Path("id") id: Long): Response<Unit>

    @POST("news/{id}/approve")
    suspend fun approveNews(@Path("id") id: Long): NewsDto

    @POST("news/{id}/reject")
    suspend fun rejectNews(@Path("id") id: Long): NewsDto

    @PATCH("news/{id}")
    suspend fun updateNews(@Path("id") id: Long, @Body body: NewsUpdateRequest): NewsDto

    @GET("news/{id}/images")
    suspend fun newsImages(@Path("id") id: Long): List<NewsImageDto>

    @Multipart
    @POST("news/{id}/images")
    suspend fun uploadNewsImage(
        @Path("id") id: Long,
        @Part file: MultipartBody.Part,
        @Part("is_cover") isCover: RequestBody,
    ): NewsImageDto

    @PATCH("news/{id}/images/{image_id}/cover")
    suspend fun setCoverImage(
        @Path("id") id: Long,
        @Path("image_id") imageId: Long,
    ): NewsImageDto

    @GET("app/latest")
    suspend fun latestVersion(): AppVersionDto

    @POST("news")
    suspend fun createNews(@Body body: NewsCreateRequest): NewsDto

    @POST("content")
    suspend fun createContentDraft(@Body body: ContentDraftCreateRequest): ContentDraftDto

    @GET("content/pending")
    suspend fun pendingContentDrafts(): List<ContentDraftDto>

    @POST("content/{id}/approve")
    suspend fun approveContentDraft(@Path("id") id: Long): ContentDraftDto

    @PATCH("content/{id}")
    suspend fun updateContentDraft(@Path("id") id: Long, @Body body: ContentDraftUpdateRequest): ContentDraftDto

    @POST("content/{id}/reject")
    suspend fun rejectContentDraft(@Path("id") id: Long): ContentDraftDto

    @GET("content/{id}/images")
    suspend fun contentImages(@Path("id") id: Long): List<NewsImageDto>

    @Multipart
    @POST("content/{id}/images")
    suspend fun uploadContentImage(
        @Path("id") id: Long,
        @Part file: MultipartBody.Part,
        @Part("is_cover") isCover: RequestBody,
    ): NewsImageDto

    @PATCH("content/{id}/images/{image_id}/cover")
    suspend fun setContentCover(
        @Path("id") id: Long,
        @Path("image_id") imageId: Long,
    ): NewsImageDto
}
