package com.app.hihlo.ui.SearchNew

import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentSearchFilterBottomSheetBinding
import com.app.hihlo.model.city_list.response.Cities
import com.app.hihlo.ui.profile.adapter.CityAdapter
import com.app.hihlo.ui.profile.view_model.EditProfileViewModel
import com.app.hihlo.utils.network_utils.Status
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class SearchFilterBottomSheetFragment : BottomSheetDialogFragment() {

    private var _binding: FragmentSearchFilterBottomSheetBinding? = null
    private val binding get() = _binding!!
    private val viewModel: EditProfileViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSearchFilterBottomSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        (view.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)

        // ─── Ensure Apply button is never hidden by the navigation bar ─────────
        // The navBarSpacer view in the layout sits below the Apply button.
        // We size it to the system navigation-bar height so the button is
        // always fully visible on both gesture-nav and 3-button-nav devices.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val navBar = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars())
            binding.navBarSpacer.layoutParams =
                binding.navBarSpacer.layoutParams.also { it.height = navBar.bottom }
            binding.navBarSpacer.requestLayout()
            windowInsets
        }

        // ─── Restore persisted filter state ───────────────────────────────────
        restoreState()

        // ─── Close button ──────────────────────────────────────────────────────
        binding.ivBack.setOnClickListener { dismiss() }

        // ─── "Search creator by" chips (single choice) ────────────────────────
        genderChips().forEach { (chip, value) ->
            chip.setOnClickListener { selectGender(value) }
        }

        // ─── Switches + ON/OFF pills ──────────────────────────────────────────
        bindSwitch(binding.switchNearby, binding.tvNearbyState)
        bindSwitch(binding.switchVerified, binding.tvVerifiedState)
        bindSwitch(binding.switchOnline, binding.tvOnlineState)
        binding.clNearby.setOnClickListener { binding.switchNearby.toggle() }
        binding.clVerified.setOnClickListener { binding.switchVerified.toggle() }
        binding.clOnline.setOnClickListener { binding.switchOnline.toggle() }

        // ─── City picker ───────────────────────────────────────────────────────
        val openCity = View.OnClickListener {
            showCitySelectionDialog { selectedCity ->
                binding.etLocation.text = selectedCity.city_name
            }
        }
        binding.etLocation.setOnClickListener(openCity)
        binding.clLocationInput.setOnClickListener(openCity)

        // ─── Category picker ───────────────────────────────────────────────────
        val categories = arrayOf(
            "Entertainment", "Education", "Sports", "Music", "Gaming", "News"
        )
        val openCategory = View.OnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("Select category")
                .setItems(categories) { _, which ->
                    binding.spinnerCategory.text = categories[which]
                }
                .show()
        }
        binding.spinnerCategory.setOnClickListener(openCategory)
        binding.clCategoryInput.setOnClickListener(openCategory)

        // ─── Reset buttons ─────────────────────────────────────────────────────
        binding.tvResetLocation.setOnClickListener  { binding.etLocation.text = "" }
        binding.ivClearLocation.setOnClickListener  { binding.etLocation.text = "" }
        binding.tvResetCategory.setOnClickListener  { binding.spinnerCategory.text = "" }
        // Header Reset: clears every control in the sheet (applied on "Apply Filters").
        binding.llResetAll.setOnClickListener {
            selectGender("All")
            binding.etLocation.text = ""
            binding.spinnerCategory.text = ""
            binding.switchNearby.isChecked = false
            binding.switchVerified.isChecked = false
            binding.switchOnline.isChecked = false
        }

        // ─── Apply ─────────────────────────────────────────────────────────────
        binding.btnApply.setOnClickListener {
            val gender        = selectedGender
            val city          = binding.etLocation.text.toString().trim()
            val category      = binding.spinnerCategory.text.toString().trim().let {
                if (it == "Select category") "" else it
            }
            val onlyVerified  = binding.switchVerified.isChecked
            val onlyOnline    = binding.switchOnline.isChecked

            // Persist to singleton so state survives re-opens
            SearchFilterState.gender       = gender
            SearchFilterState.city         = city
            SearchFilterState.category     = category
            SearchFilterState.onlyVerified = onlyVerified
            SearchFilterState.onlyOnline   = onlyOnline
            SearchFilterState.nearby       = binding.switchNearby.isChecked

            // Notify the host fragment
            parentFragmentManager.setFragmentResult(
                FILTER_REQUEST_KEY,
                bundleOf(
                    KEY_GENDER        to gender,
                    KEY_CITY          to city,
                    KEY_CATEGORY      to category,
                    KEY_ONLY_VERIFIED to onlyVerified,
                    KEY_ONLY_ONLINE   to onlyOnline
                )
            )
            dismiss()
        }
    }

    /** Currently selected "Search creator by" value: "All", "Male", "Female" or "Popular". */
    private var selectedGender: String = "All"

    private fun genderChips(): List<Pair<View, String>> = listOf(
        binding.chipAll to "All",
        binding.chipMale to "Male",
        binding.chipFemale to "Female",
        binding.chipPopular to "Popular"
    )

    private fun selectGender(value: String) {
        selectedGender = value
        genderChips().forEach { (chip, v) -> chip.isSelected = v == value }
    }

    /** Keeps the small ON/OFF pill beside a switch in step with it. */
    private fun bindSwitch(switch: SwitchCompat, label: TextView) {
        val update = { on: Boolean ->
            label.text = if (on) "ON" else "OFF"
            label.setTextColor(if (on) STATE_ON_COLOR else STATE_OFF_COLOR)
            label.setBackgroundResource(
                if (on) R.drawable.bg_sf_state_on else R.drawable.bg_sf_state_off
            )
        }
        update(switch.isChecked)
        switch.setOnCheckedChangeListener { _, isChecked -> update(isChecked) }
    }

    private fun restoreState() {
        val state = SearchFilterState
        selectGender(
            when (state.gender) {
                "Male", "Female", "Popular" -> state.gender
                else -> "All"
            }
        )
        binding.etLocation.text = state.city
        binding.spinnerCategory.text =
            if (state.category == "Select category") "" else state.category
        binding.switchNearby.isChecked   = state.nearby
        binding.switchVerified.isChecked = state.onlyVerified
        binding.switchOnline.isChecked   = state.onlyOnline
    }

    override fun getTheme(): Int = R.style.CustomBottomSheetDialogTheme

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // ─── City selection dialog (unchanged logic) ────────────────────────────────
    private fun showCitySelectionDialog(onSelected: (Cities) -> Unit) {
        val dialog = Dialog(requireContext())
        dialog.setContentView(R.layout.dialog_city_selector)

        val window = dialog.window
        window?.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        val params = window?.attributes
        params?.width   = WindowManager.LayoutParams.MATCH_PARENT
        params?.height  = WindowManager.LayoutParams.WRAP_CONTENT
        params?.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params?.y       = 50
        window?.attributes = params

        val etSearch  = dialog.findViewById<EditText>(R.id.etSearchCity)
        val rvCities  = dialog.findViewById<RecyclerView>(R.id.rvCities)

        val cityList: MutableList<Cities> = mutableListOf()
        val adapter = CityAdapter(listOf()) {
            onSelected(it)
            dialog.dismiss()
        }
        rvCities.layoutManager = LinearLayoutManager(requireContext())
        rvCities.adapter = adapter

        viewModel.hitCitiesListDataApi("", "10", "1")
        viewModel.getCitiesListLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS) {
                if (it.data?.status == 1 && it.data.code == 200) {
                    val newList = it.data.payload.cities
                    if (etSearch.text.toString().isNotEmpty()) {
                        adapter.filterList(newList)
                    } else {
                        if (newList.isNotEmpty()) {
                            cityList.clear()
                            cityList.addAll(newList)
                            adapter.filterList(cityList)
                        }
                    }
                }
            }
        }

        etSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s.toString()
                if (query.isNotEmpty()) {
                    viewModel.hitCitiesListDataApi(query, "10")
                } else {
                    adapter.filterList(cityList)
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        dialog.show()
    }

    companion object {
        const val FILTER_REQUEST_KEY  = "search_filter_result"
        const val KEY_GENDER          = "gender"
        const val KEY_CITY            = "city"
        const val KEY_CATEGORY        = "category"
        const val KEY_ONLY_VERIFIED   = "only_verified"
        const val KEY_ONLY_ONLINE     = "only_online"

        private val STATE_ON_COLOR  = Color.parseColor("#2EBA5A")
        private val STATE_OFF_COLOR = Color.parseColor("#8A898E")
    }
}
