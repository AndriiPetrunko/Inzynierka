package com.example.plantsid

import android.graphics.BitmapFactory
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryAdapter(
    private var items: List<HistoryEntry>
) : RecyclerView.Adapter<HistoryAdapter.VH>() {

    private val pl = Locale("pl", "PL")
    private val dateFmt = SimpleDateFormat("EEE d MMM", pl) // np. "wt. 10 sty"

    fun update(newItems: List<HistoryEntry>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_history, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = items[position]

        holder.tvPlantName.text = e.label

        val day = dateFmt.format(Date(e.timestamp))
            .replace(",", "") // czasem locale daje przecinek
            .lowercase(pl)

        val src = e.source.uppercase(pl)

        holder.tvMeta.text = "$day • $src"


        if (e.imagePath.isNotBlank() && File(e.imagePath).exists()) {
            val bmp = BitmapFactory.decodeFile(e.imagePath)
            holder.imgThumb.setImageBitmap(bmp)
        } else {
            holder.imgThumb.setImageResource(android.R.color.darker_gray)
        }
    }

    class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val imgThumb: ImageView = itemView.findViewById(R.id.imgThumb)
        val tvPlantName: TextView = itemView.findViewById(R.id.tvPlantName)
        val tvMeta: TextView = itemView.findViewById(R.id.tvMeta)
    }
}