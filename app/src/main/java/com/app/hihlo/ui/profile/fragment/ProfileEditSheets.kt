package com.app.hihlo.ui.profile.fragment

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DimenRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.ui.profile.view.WheelView
import com.app.hihlo.utils.MaxHeightScrollView
import com.app.hihlo.utils.SheetChrome
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale

/**
 * Sheets of Edit profile and Account Settings (Ajay 2026-12-28, screenshots): picture, gender,
 * date of birth, city and topic. A choice only marks it; Save saves it.
 */
object ProfileEditSheets {

    private const val MIN_AGE = 13
    private const val OLDEST_AGE = 100
    private const val CITY_ROWS = 7
    private const val LOAD_FAILED = "Couldn't load the list. Tap to try again."
    private const val RED = 0xFFFF5A5F.toInt()

    /** The common parts: handle, title, X, search, Save. */
    private class Shell(val context: Context, title: String, searchHint: String? = null, withSave: Boolean = true) {
        val dialog = BottomSheetDialog(context, R.style.ProfileEditSheetTheme)
        private val root = LayoutInflater.from(context).inflate(R.layout.sheet_profile_edit, null)
        val content: FrameLayout = root.findViewById(R.id.peSheetContent)
        val search: EditText = root.findViewById(R.id.peSearch)
        private val error: TextView = root.findViewById(R.id.peSheetError)
        private val save: TextView = root.findViewById(R.id.peSheetSave)
        private val saving: View = root.findViewById(R.id.peSheetSaving)
        private val keyboard = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager

        init {
            root.findViewById<TextView>(R.id.peSheetTitle).text = title
            root.findViewById<View>(R.id.peSheetClose).setOnClickListener { dialog.dismiss() }
            root.findViewById<View>(R.id.peSearchBox).isVisible = searchHint != null
            root.findViewById<View>(R.id.peSheetSaveBox).isVisible = withSave
            search.hint = searchHint
            search.setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE) hideKeyboard()
                action == EditorInfo.IME_ACTION_DONE
            }
        }

        fun px(@DimenRes id: Int) = context.resources.getDimensionPixelSize(id)

        /** A choice row and the gap under it. */
        val rowPitch get() = px(com.intuit.sdp.R.dimen._39sdp) + px(R.dimen.pe_choice_gap)

        fun hideKeyboard() {
            keyboard?.hideSoftInputFromWindow(search.windowToken, 0)
            search.clearFocus()
        }

        fun showError(message: String?, onTap: (() -> Unit)? = null) {
            error.isVisible = message != null
            error.text = message
            error.setOnClickListener(onTap?.let { tap -> View.OnClickListener { tap() } })
            error.isClickable = onTap != null
        }

        /** [chosen] = null while nothing is chosen. The same value as before only closes the sheet. */
        fun saves(current: String, chosen: () -> String?, onSave: SaveValue) = save.setOnClickListener {
            val value = chosen()
            if (value == null) return@setOnClickListener showError("Please choose one.")
            if (value == current) return@setOnClickListener dialog.dismiss()
            hideKeyboard()
            showError(null)
            busy(true)
            onSave(value) { problem ->
                if (!dialog.isShowing) return@onSave
                if (problem == null) return@onSave dialog.dismiss()
                busy(false)
                showError(problem)
            }
        }

        private fun busy(on: Boolean) {
            save.isClickable = !on
            save.text = if (on) "" else "Save"
            saving.isVisible = on
            dialog.setCancelable(!on)
        }

        fun show(): BottomSheetDialog {
            dialog.setContentView(root)
            dialog.window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
            )
            dialog.behavior.skipCollapsed = true
            dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            dialog.show()
            // The strip behind the phone buttons is black, as in the screenshots.
            SheetChrome.flushToBottom(dialog, Color.BLACK)
            return dialog
        }
    }

    // ── Edit picture ────────────────────────────────────────────────────────

    fun photo(context: Context, onCamera: () -> Unit, onGallery: () -> Unit, onRemove: (() -> Unit)?): BottomSheetDialog {
        val shell = Shell(context, "Edit picture", withSave = false)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                shell.px(com.intuit.sdp.R.dimen._12sdp), shell.px(com.intuit.sdp.R.dimen._2sdp),
                shell.px(com.intuit.sdp.R.dimen._12sdp), shell.px(com.intuit.sdp.R.dimen._14sdp)
            )
        }
        fun row(icon: Int, label: String, color: Int, onTap: () -> Unit) {
            val row = TextView(context).apply {
                text = label
                textSize = 16.6f
                setTextColor(color)
                typeface = ResourcesCompat.getFont(context, R.font.app_font_regular)
                includeFontPadding = false
                gravity = Gravity.CENTER_VERTICAL
                setPadding(shell.px(com.intuit.sdp.R.dimen._10sdp), 0, shell.px(com.intuit.sdp.R.dimen._10sdp), 0)
                val size = shell.px(com.intuit.sdp.R.dimen._18sdp)
                val picture: Drawable? = ContextCompat.getDrawable(context, icon)?.mutate()
                picture?.setBounds(0, 0, size, size)
                setCompoundDrawablesRelative(picture, null, null, null)
                compoundDrawablePadding = shell.px(com.intuit.sdp.R.dimen._11sdp)
                setBackgroundResource(ripple(context))
                setOnClickListener {
                    shell.dialog.dismiss()
                    onTap()
                }
            }
            list.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, shell.rowPitch
            ))
        }
        row(R.drawable.ic_pe_camera, "Take photo", Color.WHITE, onCamera)
        row(R.drawable.ic_pe_gallery, "Choose from gallery", Color.WHITE, onGallery)
        onRemove?.let { row(R.drawable.ic_pe_trash, "Remove picture", RED, it) }
        shell.content.addView(list)
        return shell.show()
    }

    private fun ripple(context: Context): Int {
        val value = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return value.resourceId
    }

    // ── Gender ──────────────────────────────────────────────────────────────

    fun gender(context: Context, scope: CoroutineScope, current: String, onSave: SaveValue): BottomSheetDialog {
        val shell = Shell(context, "Gender")
        val list = choiceList(shell)
        var chosen = current
        val choices = Choices(current) { chosen = it }
        list.adapter = choices
        val work = Job(scope.coroutineContext[Job])
        fun fill() {
            shell.showError(null)
            scope.launch(work) {
                val names = ProfileOptions.loadGenders().map { ProfileSaver.titleCase(it.gender_name) }
                choices.show(names)
                if (names.isEmpty()) shell.showError(LOAD_FAILED) { fill() }
            }
        }
        if (ProfileOptions.genders.isEmpty()) list.minimumHeight = 3 * shell.rowPitch
        fill()
        shell.saves(current, { chosen.ifBlank { null } }, onSave)
        shell.dialog.setOnDismissListener { work.cancel() }
        return shell.show()
    }

    // ── City ────────────────────────────────────────────────────────────────

    fun city(context: Context, scope: CoroutineScope, current: String, onSave: SaveValue): BottomSheetDialog {
        val shell = Shell(context, "City", searchHint = "Search city")
        val list = choiceList(shell)
        // Always seven rows high: nothing moves while cities load or are searched.
        shell.content.updateLayoutParams { height = CITY_ROWS * shell.rowPitch }
        shell.content.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = shell.px(com.intuit.sdp.R.dimen._5sdp) }
        list.updateLayoutParams { height = ViewGroup.LayoutParams.MATCH_PARENT }
        var chosen = current
        val choices = Choices(current) { chosen = it; shell.hideKeyboard() }
        list.adapter = choices
        val work = Job(scope.coroutineContext[Job])
        var loading = false
        var searching: Job? = null

        /** All cities loaded so far, the user's own one on top. */
        fun showAll() = choices.show((listOf(current) + ProfileOptions.cities).filter { it.isNotBlank() }.distinct())

        fun loadMore() {
            if (loading || !ProfileOptions.moreCities) return
            loading = true
            shell.showError(null)
            scope.launch(work) {
                val loaded = ProfileOptions.loadMoreCities()
                loading = false
                if (shell.search.text.isNullOrBlank()) showAll()
                if (!loaded) shell.showError(LOAD_FAILED) { loadMore() }
            }
        }

        fun search(text: String) {
            searching?.cancel()
            shell.showError(null)
            if (text.isEmpty()) return showAll()
            searching = scope.launch(work) {
                delay(300)
                val found = ProfileOptions.findCities(text)
                if (found == null) return@launch shell.showError(LOAD_FAILED) { search(text) }
                choices.show(found)
                list.scrollToPosition(0)
                if (found.isEmpty()) shell.showError("No city found.")
            }
        }

        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val last = (list.layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
                if (dy > 0 && shell.search.text.isNullOrBlank() && last >= choices.itemCount - 3) loadMore()
            }
        })
        shell.search.doAfterTextChanged { search(it?.toString()?.trim().orEmpty()) }
        showAll()
        if (ProfileOptions.cities.size < CITY_ROWS) loadMore()
        shell.saves(current, { chosen.ifBlank { null } }, onSave)
        shell.dialog.setOnDismissListener { work.cancel() }
        return shell.show()
    }

    private fun choiceList(shell: Shell) = RecyclerView(shell.context).apply {
        layoutManager = LinearLayoutManager(context)
        overScrollMode = View.OVER_SCROLL_NEVER
        itemAnimator = null
        shell.content.addView(this, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
    }

    /** Names with a round mark; the chosen one is grey with a tick. */
    private class Choices(private var chosen: String, private val onChoose: (String) -> Unit) :
        RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var names: List<String> = emptyList()

        fun show(list: List<String>) {
            names = list
            notifyDataSetChanged()
        }

        override fun getItemCount() = names.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val row = LayoutInflater.from(parent.context).inflate(R.layout.item_profile_edit_choice, parent, false)
            return object : RecyclerView.ViewHolder(row) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val name = names[position]
            val isChosen = name.equals(chosen, ignoreCase = true)
            val row = holder.itemView
            row.isSelected = isChosen
            if (isChosen) row.setBackgroundResource(R.drawable.bg_pe_grey) else row.background = null
            row.findViewById<TextView>(R.id.peChoiceName).text = name
            row.findViewById<ImageView>(R.id.peChoiceMark)
                .setImageResource(if (isChosen) R.drawable.ic_pe_radio_on else R.drawable.ic_pe_radio_off)
            row.setOnClickListener {
                chosen = name
                notifyDataSetChanged()
                onChoose(name)
            }
        }
    }

    // ── Date of birth ───────────────────────────────────────────────────────

    /** [current] and the saved value are yyyy-MM-dd. */
    fun dateOfBirth(context: Context, current: String, onSave: SaveValue): BottomSheetDialog {
        val shell = Shell(context, "Date of birth")
        val latest = Calendar.getInstance().apply { add(Calendar.YEAR, -MIN_AGE) }
        val lastYear = latest[Calendar.YEAR]
        val start = Calendar.getInstance().apply {
            time = ProfileSaver.parseDate(current) ?: latest.time
            if (after(latest)) time = latest.time
        }
        val firstYear = minOf(lastYear + MIN_AGE - OLDEST_AGE, start[Calendar.YEAR])
        val row = shell.px(com.intuit.sdp.R.dimen._34sdp)
        val height = row * (2 * WheelView.SIDE_ROWS + 1)

        fun daysIn(month: Int, year: Int): Int =
            Calendar.getInstance().apply { clear(); set(year, month, 1) }.getActualMaximum(Calendar.DAY_OF_MONTH)
        fun dayNames(count: Int) = (1..count).map { it.toString() }

        val days = WheelView(
            context, row, dayNames(daysIn(start[Calendar.MONTH], start[Calendar.YEAR])), start[Calendar.DAY_OF_MONTH] - 1
        )
        val months = WheelView(context, row, DateFormatSymbols(Locale.US).months.take(12), start[Calendar.MONTH])
        val years = WheelView(context, row, (firstYear..lastYear).map { it.toString() }, start[Calendar.YEAR] - firstYear)

        /** 30 February and dates under 13 years go to the nearest day that is allowed. */
        fun fix() {
            val year = firstYear + years.selected
            if (year == lastYear && months.selected > latest[Calendar.MONTH]) months.select(latest[Calendar.MONTH])
            days.setItems(dayNames(daysIn(months.selected, year)))
            val lastDay = latest[Calendar.DAY_OF_MONTH] - 1
            if (year == lastYear && months.selected == latest[Calendar.MONTH] && days.selected > lastDay) days.select(lastDay)
        }

        val columns = LinearLayout(context)
        mapOf(days to 236f, months to 228f, years to 274f).forEach { (wheel, weight) ->
            wheel.onSettled = { fix() }
            columns.addView(wheel, LinearLayout.LayoutParams(0, height, weight))
        }
        val side = shell.px(com.intuit.sdp.R.dimen._12sdp)
        shell.content.addView(View(context).apply { setBackgroundResource(R.drawable.bg_pe_grey) },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, row).apply {
                setMargins(side, row * WheelView.SIDE_ROWS, side, 0)
            })
        shell.content.addView(columns)
        val gap = shell.px(com.intuit.sdp.R.dimen._4sdp)
        shell.content.setPadding(0, gap, 0, gap)
        shell.saves(current.take(10), {
            fix()
            String.format(Locale.US, "%04d-%02d-%02d", firstYear + years.selected, months.selected + 1, days.selected + 1)
        }, onSave)
        return shell.show()
    }

    // ── Topic ───────────────────────────────────────────────────────────────

    fun topic(context: Context, scope: CoroutineScope, current: String, onSave: SaveValue): BottomSheetDialog {
        val shell = Shell(context, "Topic", searchHint = "Search topic")
        var chosen = current
        val chips = ChipGroup(context).apply {
            chipSpacingHorizontal = shell.px(com.intuit.sdp.R.dimen._6sdp)
            chipSpacingVertical = shell.px(R.dimen.pe_chip_gap)
            val side = shell.px(com.intuit.sdp.R.dimen._12sdp)
            setPadding(side, shell.px(com.intuit.sdp.R.dimen._7sdp), side, shell.px(com.intuit.sdp.R.dimen._5sdp))
        }
        shell.content.addView(MaxHeightScrollView(context).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            maxHeight = context.resources.displayMetrics.heightPixels / 2
            addView(chips)
        })

        fun mark() {
            for (i in 0 until chips.childCount) {
                val chip = chips.getChildAt(i) as TextView
                val on = chip.text.toString().equals(chosen, ignoreCase = true)
                chip.isSelected = on
                chip.typeface = ResourcesCompat.getFont(context, if (on) R.font.app_font_bold else R.font.app_font_regular)
                val size = shell.px(com.intuit.sdp.R.dimen._10sdp)
                val tick = if (on) ContextCompat.getDrawable(context, R.drawable.ic_pe_tick) else null
                tick?.setBounds(0, 0, size, size)
                chip.setCompoundDrawablesRelative(null, null, tick, null)
            }
        }
        fun show(names: List<String>) {
            chips.removeAllViews()
            names.forEach { name ->
                chips.addView(TextView(context).apply {
                    text = name
                    textSize = 15.4f
                    setTextColor(Color.WHITE)
                    includeFontPadding = false
                    maxLines = 1
                    gravity = Gravity.CENTER_VERTICAL
                    val pad = shell.px(com.intuit.sdp.R.dimen._12sdp)
                    setPadding(pad, 0, pad, 0)
                    compoundDrawablePadding = shell.px(com.intuit.sdp.R.dimen._6sdp)
                    setBackgroundResource(R.drawable.bg_pe_chip)
                    setOnClickListener {
                        chosen = name
                        shell.hideKeyboard()
                        mark()
                    }
                }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, shell.px(com.intuit.sdp.R.dimen._31sdp)))
            }
            mark()
        }

        val work = Job(scope.coroutineContext[Job])
        fun fill() {
            val text = shell.search.text?.toString()?.trim().orEmpty()
            val names = ProfileOptions.topics.mapNotNull { it.name?.trim()?.takeIf { n -> n.isNotEmpty() } }
            val found = names.filter { it.contains(text, ignoreCase = true) }
            show(found)
            shell.showError("No topic found.".takeIf { found.isEmpty() && names.isNotEmpty() })
        }
        fun load() {
            shell.showError(null)
            scope.launch(work) {
                if (ProfileOptions.loadTopics().isEmpty()) shell.showError(LOAD_FAILED) { load() } else fill()
            }
        }
        shell.search.doAfterTextChanged {
            // The sheet keeps its height while fewer chips are shown.
            if (shell.content.height > 0) shell.content.updateLayoutParams {
                if (height == ViewGroup.LayoutParams.WRAP_CONTENT) height = shell.content.height
            }
            fill()
        }
        if (ProfileOptions.topics.isEmpty()) load() else fill()
        shell.saves(current, { chosen.ifBlank { null } }, onSave)
        shell.dialog.setOnDismissListener { work.cancel() }
        return shell.show()
    }
}
