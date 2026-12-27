package ru.littlehelper.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import ru.littlehelper.app.BuildConfig
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.LocalTime
import javax.net.ssl.SSLException

data class AppUser(
    val id: Long,
    val fullName: String,
    val role: String,
    val activeBackgroundId: String = "bg_default",
) {
    val isTutor: Boolean get() = role == "TUTOR"
}

data class Student(val id: Long, val fullName: String, val username: String, val connected: Boolean = false)

data class TutorQuestionnaire(
    val subjects: String = "",
    val experienceYears: Int? = null,
    val lessonPrice: Int? = null,
) {
    val isEmpty: Boolean get() = subjects.isBlank() && experienceYears == null && lessonPrice == null
    val isComplete: Boolean get() = subjects.isNotBlank() && experienceYears != null && lessonPrice != null
}

data class UserSearchResult(
    val id: Long,
    val fullName: String,
    val username: String,
    val role: String,
    val questionnaire: TutorQuestionnaire? = null,
)

enum class ConnectionStatus { PENDING, ACCEPTED, REJECTED }

data class LearningConnection(
    val id: Long,
    val userId: Long,
    val fullName: String,
    val username: String,
    val status: ConnectionStatus,
    val incoming: Boolean,
)

enum class ShopItemType { FRAME, BACKGROUND }

data class ShopItem(
    val id: String,
    val name: String,
    val description: String,
    val type: ShopItemType,
    val price: Int,
    val owned: Boolean,
    val active: Boolean,
)

data class ShopCatalog(val balance: Int, val items: List<ShopItem>)

data class ShopPurchase(val itemId: String, val balance: Int, val alreadyOwned: Boolean)

data class LessonGrades(val lesson: Int? = null, val homework: Int? = null)

data class Lesson(
    val id: Long,
    val tutorId: Long,
    val tutorName: String,
    val studentId: Long,
    val studentName: String,
    val subject: String,
    val date: LocalDate,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val homework: String,
    val comment: String,
    val paid: Boolean,
    val grades: LessonGrades = LessonGrades(),
) {
    fun participantName(user: AppUser): String = if (user.isTutor) studentName else tutorName
    fun participantId(user: AppUser): Long = if (user.isTutor) studentId else tutorId
}

data class LessonDraft(
    val id: Long? = null,
    val studentId: Long? = null,
    val subject: String = "",
    val date: LocalDate,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val homework: String = "",
    val comment: String = "",
    val paid: Boolean = false,
    val grades: LessonGrades = LessonGrades(),
)

data class UserProfile(
    val username: String,
    val email: String,
    val fullName: String,
    val phone: String,
    val role: String,
    val balance: Int,
    val createdAt: String,
    val avatarBase64: String,
    val questionnaire: TutorQuestionnaire? = null,
    val lookingForTutor: Boolean? = null,
    val emailVerified: Boolean = true,
    val activeFrameId: String = "frame_default",
)

data class UserDirectoryPage(val items: List<UserSearchResult>, val hasNext: Boolean)

class ApiFailure(
    message: String,
    val unauthorized: Boolean = false,
    val status: Int? = null,
    val retryable: Boolean = status == 502 || status == 503 || status == 504,
) : Exception(message)

internal fun IOException.toApiFailure(): ApiFailure = when (this) {
    is SSLException -> ApiFailure("Не удалось установить защищённое соединение. Проверьте дату и время на устройстве.")
    is UnknownHostException -> ApiFailure("Не удалось найти адрес сервера. Проверьте интернет и настройки DNS.", retryable = true)
    is SocketTimeoutException -> ApiFailure("Сервер не ответил вовремя. Попробуйте ещё раз.", retryable = true)
    is ConnectException -> ApiFailure("Не удалось подключиться к серверу. Проверьте подключение к интернету.", retryable = true)
    else -> ApiFailure("Соединение прервалось. Проверьте интернет и повторите попытку.", retryable = true)
}

class AppRepository private constructor(context: Context) {
    private val session = context.getSharedPreferences("session", Context.MODE_PRIVATE)

    fun hasSession(): Boolean = session.contains("token")

    fun logout() {
        session.edit { clear() }
    }

    suspend fun login(email: String, password: String) {
        val response = JSONObject(request("POST", "/auth/login", JSONObject()
            .put("email", email.trim()).put("password", password), authenticated = false))
        session.edit { putString("token", response.getString("token")) }
    }

    suspend fun minimumUnassistedRegistrationAge(): Int {
        val response = request("GET", "/auth/registration-policy", authenticated = false)
        val age = try {
            JSONObject(response).optString("minimumUnassistedAge").toIntOrNull()
        } catch (_: JSONException) {
            null
        }
        if (age == null || age !in 1..120) throw ApiFailure("Сервер вернул неверные условия регистрации. Попробуйте позже.")
        return age
    }

    suspend fun requestParentalConsent(birthDate: String, childEmail: String, parentEmail: String): String {
        val body = JSONObject().put("birthDate", birthDate).put("childEmail", childEmail.trim()).put("parentEmail", parentEmail.trim())
        return JSONObject(request("POST", "/auth/parental-consent/requests", body, authenticated = false)).getString("ticket")
    }

    suspend fun parentalConsentApproved(ticket: String): Boolean {
        val body = JSONObject().put("ticket", ticket)
        return JSONObject(request("POST", "/auth/parental-consent/status", body, authenticated = false)).getBoolean("approved")
    }

    suspend fun register(username: String, fullName: String, phone: String, role: String,
                         email: String, password: String, birthDate: String, personalConsent: Boolean, consentTicket: String?): Boolean {
        val body = JSONObject().put("username", username.trim()).put("fullName", fullName.trim())
            .put("phone", phone.trim().ifEmpty { null } ?: JSONObject.NULL).put("role", role)
            .put("email", email.trim()).put("password", password).put("birthDate", birthDate).put("personalDataConsent", personalConsent)
        if (consentTicket != null) body.put("consentTicket", consentTicket)
        val response = JSONObject(request("POST", "/auth/register", body, authenticated = false))
        if (response.isNull("token")) return false
        session.edit { putString("token", response.getString("token")) }
        return true
    }

    suspend fun verifyEmail(email: String, code: String) {
        val body = JSONObject().put("email", email.trim()).put("code", code.trim())
        val response = JSONObject(request("POST", "/auth/verify-email", body, authenticated = false))
        session.edit { putString("token", response.getString("token")) }
    }

    suspend fun resendVerification(email: String, password: String) {
        request("POST", "/auth/resend-verification", JSONObject().put("email", email.trim())
            .put("password", password), authenticated = false)
    }

    suspend fun requestPasswordReset(email: String) {
        request("POST", "/auth/request-password-reset", JSONObject().put("email", email.trim()), authenticated = false)
    }

    suspend fun resetPassword(email: String, code: String, password: String) {
        val body = JSONObject().put("email", email.trim()).put("code", code).put("password", password)
        request("POST", "/auth/reset-password", body, authenticated = false)
    }

    suspend fun changePassword(current: String, replacement: String) {
        request("PUT", "/users/me/password", JSONObject().put("currentPassword", current).put("newPassword", replacement))
        logout()
    }

    suspend fun deleteAccount(password: String) {
        request("DELETE", "/users/me", JSONObject().put("password", password))
        logout()
    }

    suspend fun currentUser(): AppUser {
        val user = JSONObject(request("GET", "/users/me"))
        return AppUser(
            user.getLong("id"), user.getString("fullName"), user.getString("role"),
            user.optString("activeBackgroundId", "bg_default"),
        )
    }

    suspend fun profile(): UserProfile = parseProfile(JSONObject(request("GET", "/users/me")))

    suspend fun updateProfile(profile: UserProfile, currentPassword: String? = null): UserProfile {
        val body = JSONObject().put("username", profile.username.trim())
            .put("email", profile.email.trim()).put("fullName", profile.fullName.trim())
            .put("phone", profile.phone.trim().ifEmpty { null } ?: JSONObject.NULL)
            .put("avatarBase64", profile.avatarBase64)
        currentPassword?.let { body.put("currentPassword", it) }
        profile.questionnaire?.let { questionnaire ->
            body.put("questionnaire", JSONObject().put("subjects", questionnaire.subjects.trim())
                .put("experienceYears", questionnaire.experienceYears ?: JSONObject.NULL)
                .put("lessonPrice", questionnaire.lessonPrice ?: JSONObject.NULL))
        }
        profile.lookingForTutor?.let { body.put("lookingForTutor", it) }
        return parseProfile(JSONObject(request("PUT", "/users/me", body)))
    }

    private fun parseProfile(value: JSONObject) = UserProfile(
        value.getString("username"), value.getString("email"), value.getString("fullName"),
        value.optionalText("phone"), value.getString("role"), value.getInt("balance"),
        value.getString("createdAt"), value.optionalText("avatarBase64"),
        parseQuestionnaire(value),
        if (value.isNull("lookingForTutor")) null else value.getBoolean("lookingForTutor"),
        value.optBoolean("emailVerified", true),
        value.optString("activeFrameId", "frame_default"),
    )

    private fun parseQuestionnaire(user: JSONObject): TutorQuestionnaire? =
        user.optJSONObject("questionnaire")?.let {
            TutorQuestionnaire(it.getString("subjects"), it.getInt("experienceYears"), it.getInt("lessonPrice"))
        }

    suspend fun students(): List<Student> {
        val array = JSONArray(request("GET", "/lessons/students"))
        return List(array.length()) { index ->
            val user = array.getJSONObject(index)
            Student(user.getLong("id"), user.getString("fullName"), user.getString("username"), user.optBoolean("connected"))
        }
    }

    suspend fun searchUsers(query: String): List<UserSearchResult> {
        val encodedQuery = URLEncoder.encode(query, Charsets.UTF_8.name())
        return parseSearchResults(JSONArray(request("GET", "/users/search?q=$encodedQuery")))
    }

    suspend fun userDirectory(page: Int): UserDirectoryPage {
        val result = JSONObject(request("GET", "/users/directory?page=$page"))
        return UserDirectoryPage(parseSearchResults(result.getJSONArray("items")), result.getBoolean("hasNext"))
    }

    private fun parseSearchResults(results: JSONArray): List<UserSearchResult> =
        List(results.length()) { index ->
            val user = results.getJSONObject(index)
            UserSearchResult(user.getLong("id"), user.getString("fullName"), user.getString("username"),
                user.getString("role"), parseQuestionnaire(user))
        }

    suspend fun connections(): List<LearningConnection> {
        val array = JSONArray(request("GET", "/connections"))
        return List(array.length()) { index -> parseConnection(array.getJSONObject(index)) }
    }

    suspend fun requestConnection(userId: Long): LearningConnection = parseConnection(
        JSONObject(request("POST", "/connections", JSONObject().put("userId", userId))),
    )

    suspend fun decideConnection(id: Long, accept: Boolean): LearningConnection = parseConnection(
        JSONObject(request("PUT", "/connections/$id/decision", JSONObject().put("accept", accept))),
    )

    private fun parseConnection(value: JSONObject) = LearningConnection(
        value.getLong("id"), value.getLong("userId"), value.getString("fullName"), value.getString("username"),
        ConnectionStatus.valueOf(value.getString("status")), value.getBoolean("incoming"),
    )

    suspend fun shopCatalog(): ShopCatalog = parseShopCatalog(JSONObject(request("GET", "/shop")))

    suspend fun applyShopAppearance(itemId: String): ShopCatalog =
        parseShopCatalog(JSONObject(request("PUT", "/shop/appearance", JSONObject().put("itemId", itemId))))

    private fun parseShopCatalog(response: JSONObject): ShopCatalog {
        val items = response.getJSONArray("items")
        return ShopCatalog(response.getInt("balance"), List(items.length()) { index ->
            val item = items.getJSONObject(index)
            val id = item.getString("id")
            ShopItem(
                id = id,
                name = item.getString("name"),
                description = item.getString("description"),
                type = ShopItemType.valueOf(item.getString("type")),
                price = item.getInt("price"),
                owned = item.getBoolean("owned"),
                active = item.optBoolean("active", id == "frame_default" || id == "bg_default"),
            )
        })
    }

    suspend fun buyShopItem(itemId: String): ShopPurchase {
        val response = JSONObject(request("POST", "/shop/purchases", JSONObject().put("itemId", itemId)))
        return ShopPurchase(response.getString("itemId"), response.getInt("balance"), response.getBoolean("alreadyOwned"))
    }

    suspend fun lessons(date: LocalDate, weekly: Boolean = false): List<Lesson> {
        val path = if (weekly) "/lessons/week" else "/lessons"
        val array = JSONArray(request("GET", "$path?date=$date"))
        return List(array.length()) { index ->
            val item = array.getJSONObject(index)
            val grades = item.optJSONObject("grades")
            Lesson(item.getLong("id"), item.getLong("tutorId"), item.getString("tutorName"),
                item.getLong("studentId"), item.getString("studentName"), item.getString("subject"),
                LocalDate.parse(item.getString("date")), LocalTime.parse(item.getString("startTime")),
                LocalTime.parse(item.getString("endTime")), item.optionalText("homework"),
                item.optionalText("comment"), item.getBoolean("paid"),
                LessonGrades(grades?.optionalInt("lesson"), grades?.optionalInt("homework")))
        }
    }

    suspend fun saveLesson(draft: LessonDraft) {
        val body = JSONObject().put("studentId", draft.studentId).put("subject", draft.subject.trim())
            .put("date", draft.date.toString()).put("startTime", draft.startTime.toString())
            .put("endTime", draft.endTime.toString()).put("homework", draft.homework.trim())
            .put("comment", draft.comment.trim()).put("paid", draft.paid)
            .put("grades", JSONObject().put("lesson", draft.grades.lesson ?: JSONObject.NULL)
                .put("homework", draft.grades.homework ?: JSONObject.NULL))
        if (draft.id == null) {
            request("POST", "/lessons", body)
        } else {
            request("PUT", "/lessons/${draft.id}", body)
        }
    }

    suspend fun deleteLesson(id: Long) {
        request("DELETE", "/lessons/$id")
    }

    private suspend fun request(method: String, path: String, body: JSONObject? = null,
                                authenticated: Boolean = true): String = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = URL("${BuildConfig.API_BASE_URL.trimEnd('/')}/api/v1$path")
                .openConnection() as HttpURLConnection
            connection.requestMethod = method
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept", "application/json")
            if (authenticated) {
                val token = session.getString("token", null)
                    ?: throw ApiFailure("Войдите в аккаунт", unauthorized = true)
                connection.setRequestProperty("Authorization", "Bearer $token")
            }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = runCatching { JSONObject(response).optString("message") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: "Не удалось выполнить запрос. Повторите попытку."
                throw ApiFailure(message, unauthorized = status == 401, status = status)
            }
            response
        } catch (error: IOException) {
            throw error.toApiFailure()
        } finally {
            connection?.disconnect()
        }
    }

    private fun JSONObject.optionalText(key: String): String = if (isNull(key)) "" else getString(key)

    private fun JSONObject.optionalInt(key: String): Int? = if (isNull(key)) null else getInt(key)

    companion object {
        @Volatile private var instance: AppRepository? = null

        fun get(context: Context): AppRepository = instance ?: synchronized(this) {
            instance ?: AppRepository(context.applicationContext).also { instance = it }
        }
    }
}

