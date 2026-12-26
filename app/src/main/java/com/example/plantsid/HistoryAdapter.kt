package com.example.plantsid

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class HistoryAdapter(

    private val scope: CoroutineScope,

    private val onItemClick: (HistoryEntry) -> Unit,

    private val onDeleteClick: (HistoryEntry) -> Unit

) : ListAdapter<HistoryEntry, HistoryAdapter.VH>(
    HistoryDiffCallback()
) {

    // Porównywanie elementów listy
    private class HistoryDiffCallback :
        DiffUtil.ItemCallback<HistoryEntry>() {

        override fun areItemsTheSame(
            oldItem: HistoryEntry,
            newItem: HistoryEntry
        ): Boolean {

            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(
            oldItem: HistoryEntry,
            newItem: HistoryEntry
        ): Boolean {

            return oldItem == newItem
        }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): VH {

        val view = LayoutInflater
            .from(parent.context)
            .inflate(
                R.layout.item_history,
                parent,
                false
            )

        return VH(view)
    }

    override fun onBindViewHolder(
        holder: VH,
        position: Int
    ) {

        val entry = getItem(position)

        holder.tvPlantName.text =
            entry.displayName

        holder.tvMeta.text =
            entry.formattedDate

        holder.tvSource.text =
            entry.formattedSource

        // Kolorowy wskaźnik pewności
        setupConfidence(
            holder,
            entry
        )

        // Zatrzymanie poprzedniego wczytywania zdjęcia
        holder.imageJob?.cancel()

        holder.imageJob = null

        holder.imgThumb.setImageResource(
            android.R.drawable.ic_menu_gallery
        )

        holder.imgThumb.contentDescription =
            "Zdjęcie rośliny ${entry.displayName}"

        // Asynchroniczne wczytywanie miniatury
        if (entry.imagePath.isNotBlank()) {

            holder.imageJob = scope.launch {

                val bitmap = withContext(Dispatchers.IO) {

                    try {

                        val file = File(entry.imagePath)

                        if (file.isFile) {

                            BitmapFactory.decodeFile(
                                file.absolutePath
                            )

                        } else {

                            null
                        }

                    } catch (_: Exception) {

                        null
                    }
                }

                if (bitmap != null) {

                    holder.imgThumb.setImageBitmap(bitmap)
                }
            }
        }

        // Kliknięcie karty
        holder.itemView.setOnClickListener {

            onItemClick(entry)
        }

        // Przytrzymanie karty
        holder.itemView.setOnLongClickListener {

            onDeleteClick(entry)

            true
        }

        // Kliknięcie kosza
        holder.btnDelete.setOnClickListener {

            onDeleteClick(entry)
        }

        holder.btnDelete.contentDescription =
            "Usuń rozpoznanie ${entry.displayName}"
    }

    // Ustawianie koloru zależnie od pewności
    private fun setupConfidence(
        holder: VH,
        entry: HistoryEntry
    ) {

        val confidence = entry.confidence

        val backgroundColor: String
        val textColor: String

        when {

            confidence == null -> {

                backgroundColor = "#ECEFF1"

                textColor = "#455A64"
            }

            confidence >= 0.95f -> {

                backgroundColor = "#D2F2DC"

                textColor = "#156B35"
            }

            confidence >= 0.85f -> {

                backgroundColor = "#E1F1E5"

                textColor = "#326B40"
            }

            confidence >= 0.60f -> {

                backgroundColor = "#FFF3CD"

                textColor = "#805900"
            }

            else -> {

                backgroundColor = "#FDE6E4"

                textColor = "#A12A25"
            }
        }

        val density =
            holder.itemView.resources.displayMetrics.density

        val backgroundShape = GradientDrawable().apply {

            shape = GradientDrawable.RECTANGLE

            cornerRadius = 20f * density

            setColor(
                Color.parseColor(backgroundColor)
            )
        }

        holder.tvConfidence.apply {

            background = backgroundShape

            setTextColor(
                Color.parseColor(textColor)
            )

            text = if (confidence != null) {

                "Pewność ${entry.formattedConfidence}"

            } else {

                "Brak danych"
            }

            contentDescription = if (confidence != null) {

                "Pewność modelu ${entry.formattedConfidence}"

            } else {

                "Brak informacji o pewności modelu"
            }
        }
    }

    override fun onViewRecycled(holder: VH) {

        holder.imageJob?.cancel()

        holder.imageJob = null

        holder.imgThumb.setImageDrawable(null)

        super.onViewRecycled(holder)
    }

    class VH(itemView: View) :
        RecyclerView.ViewHolder(itemView) {

        val imgThumb: ImageView =
            itemView.findViewById(R.id.imgThumb)

        val tvPlantName: TextView =
            itemView.findViewById(R.id.tvPlantName)

        val tvMeta: TextView =
            itemView.findViewById(R.id.tvMeta)

        val tvSource: TextView =
            itemView.findViewById(R.id.tvHistorySource)

        val tvConfidence: TextView =
            itemView.findViewById(R.id.tvHistoryConfidence)

        val btnDelete: ImageButton =
            itemView.findViewById(R.id.btnDeleteHistoryEntry)

        var imageJob: Job? = null
    }
}