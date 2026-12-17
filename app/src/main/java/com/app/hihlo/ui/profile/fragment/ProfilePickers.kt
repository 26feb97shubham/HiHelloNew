package com.app.hihlo.ui.profile.fragment

import android.app.DatePickerDialog
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.model.city_list.response.Cities
import com.app.hihlo.model.interest_list.response.Interests
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.ui.profile.adapter.CityAdapter
import com.app.hihlo.ui.profile.adapter.InterestAdapter
import com.app.hihlo.utils.uiDensity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Picker pages of the single-field editor (ProfileFieldEditor with onBoxTap): date of birth,
 * City list, Topic list. Shared by Account Settings and Edit profile (Ajay 2026-12-17: Edit
 * profile fields save one by one like Account Settings). Lists are kept between openings.
 */
object ProfilePickers {

    private val cityCache = mutableListOf<Cities>()
    private var cityNextPage = 1
    private var cityHasMore = true
    private var topicCache: List<Interests> = emptyList()

    fun datePicker(picker: ProfileFieldEditor.Picker, currentDob: String?) {
        val max = Calendar.getInstance().apply { add(Calendar.YEAR, -13) }
        val start = (currentDob?.let { parseDob(it) } ?: max)
        val dialog = DatePickerDialog(
            picker.context,
            R.style.SpinnerDatePickerDialog,
            { _, year, month, day ->
                val c = Calendar.getInstance().apply { set(year, month, day) }
                picker.setValue(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time))
            },
            start.get(Calendar.YEAR), start.get(Calendar.MONTH), start.get(Calendar.DAY_OF_MONTH)
        )
        dialog.datePicker.maxDate = max.timeInMillis
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.window?.setGravity(Gravity.BOTTOM)
    }

    private fun parseDob(raw: String): Calendar? = try {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(raw.take(10))
            ?.let { d -> Calendar.getInstance().apply { time = d } }
            ?.takeIf { it.before(Calendar.getInstance().apply { add(Calendar.YEAR, -13) }) }
    } catch (_: Exception) {
        null
    }

    /** List card under the box, same look as the Edit profile City / Topic lists. */
    private fun listCard(picker: ProfileFieldEditor.Picker): Triple<View, EditText, RecyclerView> {
        val card = LayoutInflater.from(picker.context).inflate(R.layout.dialog_edit_profile_dropdown, null)
        val rv = card.findViewById<RecyclerView>(R.id.rvCities)
        rv.layoutManager = LinearLayoutManager(picker.context)
        rv.overScrollMode = View.OVER_SCROLL_NEVER
        val d = picker.context.resources.displayMetrics
        rv.layoutParams.height = minOf((240 * d.uiDensity).toInt(), (d.heightPixels * 0.35f).toInt())
        return Triple(card, card.findViewById<EditText>(R.id.etSearchCity), rv)
    }

    fun cityList(scope: CoroutineScope, picker: ProfileFieldEditor.Picker) {
        val (card, search, rv) = listCard(picker)
        val adapter = CityAdapter(cityCache.toList()) {
            picker.setValue(it.city_name)
            picker.closeList()
        }
        rv.adapter = adapter
        var loadingPage = false
        var searchJob: kotlinx.coroutines.Job? = null
        fun loadNextPage() {
            if (loadingPage || !cityHasMore) return
            loadingPage = true
            scope.launch {
                val res = try {
                    withContext(Dispatchers.IO) { ApiRepository().getCitiesListApi("", "10", cityNextPage.toString()) }
                } catch (_: Exception) { null }
                loadingPage = false
                if (res?.status == 1 && res.code == 200) {
                    val more = res.payload.cities
                    if (more.isEmpty()) cityHasMore = false
                    cityCache.addAll(more.filter { c -> cityCache.none { it.city_name == c.city_name } })
                    cityNextPage++
                    if (search.text.isNullOrEmpty()) adapter.filterList(cityCache.toList())
                }
            }
        }
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val count = recyclerView.adapter?.itemCount ?: 0
                if (dy > 0 && count > 0 && lm.findLastVisibleItemPosition() >= count - 3 &&
                    search.text.isNullOrEmpty()) loadNextPage()
            }
        })
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString()?.trim().orEmpty()
                searchJob?.cancel()
                if (query.isEmpty()) {
                    adapter.filterList(cityCache.toList())
                    return
                }
                searchJob = scope.launch {
                    val res = try {
                        withContext(Dispatchers.IO) { ApiRepository().getCitiesListApi(query, "10") }
                    } catch (_: Exception) { null }
                    if (res?.status == 1 && res.code == 200 && search.text.toString().trim() == query) {
                        adapter.filterList(res.payload.cities)
                    }
                }
            }
        })
        picker.showList(card)
        if (cityCache.isEmpty()) loadNextPage()
    }

    fun topicList(scope: CoroutineScope, picker: ProfileFieldEditor.Picker) {
        val (card, search, rv) = listCard(picker)
        val adapter = InterestAdapter(topicCache) {
            picker.setValue(it.name.orEmpty())
            picker.closeList()
        }
        rv.adapter = adapter
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString().orEmpty()
                adapter.filterList(topicCache.filter { it.name?.contains(q, ignoreCase = true) == true })
            }
        })
        picker.showList(card)
        if (topicCache.isEmpty()) {
            scope.launch {
                val res = try {
                    withContext(Dispatchers.IO) { ApiRepository().getInterestListApi() }
                } catch (_: Exception) { null }
                val list = res?.takeIf { it.status == 1 && it.code == 200 }?.payload?.rows.orEmpty()
                if (list.isNotEmpty()) {
                    topicCache = list
                    val q = search.text?.toString().orEmpty()
                    adapter.filterList(list.filter { it.name?.contains(q, ignoreCase = true) == true })
                }
            }
        }
    }
}
