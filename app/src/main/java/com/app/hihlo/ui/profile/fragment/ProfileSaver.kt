package com.app.hihlo.ui.profile.fragment

import android.content.Context
import com.app.hihlo.model.edit_profile.request.EditProfileRequest
import com.app.hihlo.model.gender_list.Gender
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.model.interest_list.response.Interests
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import retrofit2.HttpException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Genders, topics and cities of the profile sheets, kept between openings. */
object ProfileOptions {
    var genders: List<Gender> = emptyList()
        private set
    var topics: List<Interests> = emptyList()
        private set
    val cities = mutableListOf<String>()
    private var nextCityPage = 1
    private val oneCityPage = Mutex()
    var moreCities = true
        private set

    suspend fun loadGenders(): List<Gender> {
        if (genders.isEmpty()) {
            val answer = ask { ApiRepository().getGenderListApi("login") }
            if (answer?.status == 1 && answer.code == 200) genders = answer.payload.genderList
        }
        return genders
    }

    suspend fun loadTopics(): List<Interests> {
        if (topics.isEmpty()) {
            val answer = ask { ApiRepository().getInterestListApi() }
            if (answer?.status == 1 && answer.code == 200) topics = answer.payload?.rows.orEmpty()
        }
        return topics
    }

    /** Adds the next page to [cities]; false when it could not be loaded. */
    suspend fun loadMoreCities(): Boolean = oneCityPage.withLock {
        val page = findCities("", nextCityPage) ?: return false
        if (page.isEmpty()) moreCities = false
        cities += page.filter { it !in cities }
        nextCityPage++
        true
    }

    suspend fun findCities(search: String, page: Int = 1): List<String>? {
        val answer = ask { ApiRepository().getCitiesListApi(search, CITY_PAGE, page.toString()) }
        return answer?.takeIf { it.status == 1 && it.code == 200 }?.payload?.cities?.map { it.city_name }
    }

    private suspend fun <T> ask(call: suspend () -> T): T? = try {
        withContext(Dispatchers.IO) { call() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private const val CITY_PAGE = "10"
}

/** Saves the profile through edit-profile, which replaces every field, so all are sent. */
object ProfileSaver {
    const val FAILED = "Couldn't save. Please try again."

    /** Null when saved, else the message to show. */
    suspend fun save(context: Context, user: UserDetailsX): String? {
        val genders = ProfileOptions.loadGenders()
        val gender = genders.firstOrNull { it.gender_name.equals(user.gender?.trim(), ignoreCase = true) }
            ?: genders.firstOrNull()
            ?: return FAILED
        val request = EditProfileRequest(
            name = user.name.orEmpty(),
            username = "@" + cleanUsername(user.username),
            phone = user.phone.orEmpty(),
            dob = user.dob.orEmpty(),
            gender_id = gender.id.toString(),
            email = user.email.orEmpty(),
            city = user.city.orEmpty(),
            country = user.country.orEmpty(),
            interestName = user.interest_name.orEmpty(),
            profileImageUrl = user.profile_image.orEmpty(),
            about = user.about.orEmpty()
        )
        val login = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)
        val answer = try {
            withContext(Dispatchers.IO) {
                ApiRepository().getEditProfileApi("Bearer ${login?.payload?.authToken}", request)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            return messageOf(e) ?: FAILED
        } catch (_: Exception) {
            return FAILED
        }
        if (answer.status != 1 || answer.code != 200) return answer.message.takeIf { it.isNotBlank() } ?: FAILED
        rememberLogin(context, user, answer.payload.user.id)
        return null
    }

    private fun messageOf(e: HttpException): String? = try {
        e.response()?.errorBody()?.string()
            ?.let { JSONObject(it).optString("message") }
            ?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    private fun rememberLogin(context: Context, user: UserDetailsX, id: Int?) {
        val login = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA) ?: return
        login.payload?.apply {
            userId = id ?: userId
            city = user.city
            country = user.country
            dob = user.dob
            email = user.email
            name = user.name
            phone = user.phone
            profileImage = user.profile_image
            username = user.username
            userName = user.username
        }
        Preferences.setCustomModelPreference(context, LOGIN_DATA, login)
    }

    /** Without "@", lower case. */
    fun cleanUsername(raw: String?): String = raw?.trim()?.replace("@", "")?.lowercase().orEmpty()

    /** "uttar pradesh" is shown as "Uttar Pradesh". */
    fun titleCase(raw: String?): String = raw?.trim().orEmpty().lowercase()
        .split(" ").joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }

    fun parseDate(raw: String?): Date? {
        if (raw.isNullOrBlank()) return null
        for (pattern in listOf("yyyy-MM-dd", "dd-MM-yyyy", "dd/MM/yyyy")) {
            try {
                return SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(raw.take(10)) ?: continue
            } catch (_: java.text.ParseException) {
                continue
            }
        }
        return null
    }

    /** "4 April 1994". */
    fun longDate(raw: String?): String =
        parseDate(raw)?.let { SimpleDateFormat("d MMMM yyyy", Locale.US).format(it) } ?: raw.orEmpty()
}
