package com.mayankmandrai.zevon.ui

import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import com.mayankmandrai.zevon.R
import com.mayankmandrai.zevon.core.ChatEntry
import com.mayankmandrai.zevon.databinding.ItemChatBinding

class ChatAdapter(private val items: MutableList<ChatEntry>) :
    RecyclerView.Adapter<ChatAdapter.VH>() {

    inner class VH(val binding: ItemChatBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemChatBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val root = holder.binding.root as LinearLayout
        val bubble = holder.binding.bubbleContainer

        if (item.isUser) {
            root.gravity = Gravity.END
            bubble.setBackgroundResource(R.drawable.bg_pill_cyan)
            holder.binding.tvSender.text = "MAYANK"
            holder.binding.tvSender.setTextColor(Color.parseColor("#8B5CF6"))
        } else {
            root.gravity = Gravity.START
            bubble.setBackgroundResource(R.drawable.bg_card_dark)
            holder.binding.tvSender.text = if (item.tag.isNotBlank()) "ZEVON · ${item.tag}" else "ZEVON"
            holder.binding.tvSender.setTextColor(Color.parseColor("#00E5FF"))
        }
        holder.binding.tvMessage.text = item.text
    }

    override fun getItemCount(): Int = items.size

    fun add(entry: ChatEntry) {
        items.add(entry)
        notifyItemInserted(items.size - 1)
    }
}
