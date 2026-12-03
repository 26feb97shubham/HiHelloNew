package com.app.hihlo.imageVideoConverter

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.musicbrainz.CustomMusicApi
import com.app.hihlo.musicbrainz.MusicSong
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class MusicPickerBottomSheet : BottomSheetDialogFragment() {

    var onMusicSelected: ((String, String) -> Unit)? = null

    private var songs = mutableListOf<MusicSong>()
    private lateinit var rvMusic: RecyclerView
    private lateinit var etSearchMusic: EditText
    private lateinit var pbLoading: ProgressBar
    
    private val musicApi: CustomMusicApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://musicapi.x007.workers.dev/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(CustomMusicApi::class.java)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.bottom_sheet_music_picker, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        rvMusic = view.findViewById(R.id.rvMusic)
        etSearchMusic = view.findViewById(R.id.etSearchMusic)
        pbLoading = view.findViewById(R.id.pbLoading)

        rvMusic.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val v = LayoutInflater.from(parent.context).inflate(R.layout.item_music, parent, false)
                return object : RecyclerView.ViewHolder(v) {}
            }

            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val tvSongName = holder.itemView.findViewById<TextView>(R.id.tvSongName)
                val tvArtistName = holder.itemView.findViewById<TextView>(R.id.tvArtistName)
                val ivAlbumArt = holder.itemView.findViewById<ImageView>(R.id.ivAlbumArt)
                
                val song = songs[position]
                tvSongName.text = song.title
                tvArtistName.text = "Music" // API doesn't provide explicit artist in this response sometimes, or it's mixed in title.
                
                Glide.with(holder.itemView.context)
                    .load(song.img)
                    .placeholder(android.R.drawable.ic_media_play)
                    .into(ivAlbumArt)
                
                holder.itemView.setOnClickListener {
                    fetchAndSelectSong(song)
                }
            }

            override fun getItemCount() = songs.size
        }
        
        etSearchMusic.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val query = etSearchMusic.text.toString().trim()
                if (query.isNotEmpty()) {
                    searchSongs(query)
                }
                true
            } else {
                false
            }
        }
        
        // Initial default search
        searchSongs("hit")
    }
    
    private fun fetchAndSelectSong(song: MusicSong) {
        lifecycleScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                pbLoading.visibility = View.VISIBLE
                rvMusic.visibility = View.GONE
            }
            try {
                val response = musicApi.fetchSong(song.id)
                if (response.isSuccessful && response.body()?.status == 200) {
                    val streamUrl = response.body()?.response
                    if (!streamUrl.isNullOrEmpty()) {
                        withContext(Dispatchers.Main) {
                            onMusicSelected?.invoke(song.title, streamUrl)
                            dismiss()
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Failed to fetch stream", Toast.LENGTH_SHORT).show()
                        pbLoading.visibility = View.GONE
                        rvMusic.visibility = View.VISIBLE
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    pbLoading.visibility = View.GONE
                    rvMusic.visibility = View.VISIBLE
                }
            }
        }
    }
    
    private fun searchSongs(query: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                pbLoading.visibility = View.VISIBLE
                rvMusic.visibility = View.GONE
            }
            try {
                val response = musicApi.searchSongs(query)
                if (response.isSuccessful && response.body()?.status == 200) {
                    val searchResults = response.body()?.response ?: emptyList()
                    withContext(Dispatchers.Main) {
                        songs.clear()
                        songs.addAll(searchResults)
                        rvMusic.adapter?.notifyDataSetChanged()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                withContext(Dispatchers.Main) {
                    pbLoading.visibility = View.GONE
                    rvMusic.visibility = View.VISIBLE
                }
            }
        }
    }
}
