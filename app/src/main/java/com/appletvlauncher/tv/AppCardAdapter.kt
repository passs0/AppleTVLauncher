package com.appletvlauncher.tv

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class AppCardAdapter(
    private val typography: Typography,
    private val isTopShelf: Boolean,
    private val onClick: (AppItem) -> Unit,
    private val onLongClick: (AppItem) -> Unit,
    private val onContinueClick: ((ContinueItem) -> Unit)? = null,
    private val onContinueFocused: ((ContinueItem) -> Unit)? = null,
    private val onInputsClick: (() -> Unit)? = null,
    private val onSettingsClick: (() -> Unit)? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    var textScale: Float = 1.0f

    companion object {
        const val VIEW_TYPE_HEADER = 0
        const val VIEW_TYPE_CONTINUE = 1
        const val VIEW_TYPE_TOP_SHELF = 2
        const val VIEW_TYPE_APP = 3
    }

    private var continueItems: List<ContinueItem> = emptyList()
    private var topShelfItems: List<AppItem> = emptyList()
    private var gridItems: List<AppItem> = emptyList()
    private var clockText: String = ""
    private var userNameText: String = ""

    fun submitUnified(
        continueList: List<ContinueItem>,
        topShelf: List<AppItem>,
        grid: List<AppItem>,
        clock: String,
        userName: String = ""
    ) {
        continueItems = continueList
        topShelfItems = topShelf
        gridItems = grid
        clockText = clock
        userNameText = userName
        notifyDataSetChanged()
    }

    fun submitList(newItems: List<AppItem>) {
        gridItems = newItems
        notifyDataSetChanged()
    }

    fun updateClock(clock: String) {
        if (clock == clockText) return
        clockText = clock
        if (!isTopShelf && itemCount > 0) {
            notifyItemChanged(0)
        }
    }

    override fun getItemViewType(position: Int): Int {
        if (isTopShelf) return VIEW_TYPE_APP
        var idx = 0
        if (position == idx) return VIEW_TYPE_HEADER
        idx++
        if (continueItems.isNotEmpty()) {
            if (position == idx) return VIEW_TYPE_CONTINUE
            idx++
        }
        if (topShelfItems.isNotEmpty()) {
            if (position == idx) return VIEW_TYPE_TOP_SHELF
        }
        return VIEW_TYPE_APP
    }

    override fun getItemCount(): Int {
        if (isTopShelf) return gridItems.size
        var count = 1
        if (continueItems.isNotEmpty()) count++
        if (topShelfItems.isNotEmpty()) count++
        return count + gridItems.size
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_HEADER -> HeaderViewHolder(inflater.inflate(R.layout.item_header, parent, false))
            VIEW_TYPE_CONTINUE -> ContinueRowViewHolder(inflater.inflate(R.layout.item_continue_watching, parent, false))
            VIEW_TYPE_TOP_SHELF -> TopShelfViewHolder(inflater.inflate(R.layout.item_top_shelf, parent, false))
            else -> {
                val view = inflater.inflate(R.layout.item_app_card, parent, false)
                val density = parent.resources.displayMetrics.density
                val measuredContent = parent.measuredWidth - parent.paddingLeft - parent.paddingRight
                val avail = if (measuredContent > 0) {
                    measuredContent
                } else {
                    parent.resources.displayMetrics.widthPixels - (104 * density).toInt()
                }
                val cardWidthPx = avail / 6
                val innerWidthPx = (cardWidthPx - (20 * density).toInt()).coerceAtLeast(80)
                val sleekHeight = (innerWidthPx * 3) / 5

                if (isTopShelf) {
                    view.layoutParams = RecyclerView.LayoutParams(cardWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
                    val padH = (10 * density).toInt()
                    val padV = (4 * density).toInt()
                    view.setPadding(padH, padV, padH, padV)
                }
                val cardContainer = view.findViewById<FrameLayout>(R.id.cardContainer)
                cardContainer.layoutParams = cardContainer.layoutParams.apply {
                    height = sleekHeight
                }
                AppViewHolder(view)
            }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is HeaderViewHolder -> holder.bind(clockText)
            is ContinueRowViewHolder -> holder.bind(continueItems)
            is TopShelfViewHolder -> holder.bind(topShelfItems)
            is AppViewHolder -> {
                val appIndex = if (isTopShelf) {
                    position
                } else {
                    var offset = 1
                    if (continueItems.isNotEmpty()) offset++
                    if (topShelfItems.isNotEmpty()) offset++
                    position - offset
                }
                holder.bind(gridItems[appIndex])
            }
        }
    }

    inner class HeaderViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvSectionTitle: TextView = itemView.findViewById(R.id.tvSectionTitle)
        private val tvClock: TextView = itemView.findViewById(R.id.tvClock)
        private val tvUserName: TextView = itemView.findViewById(R.id.tvUserName)
        private val tvUserAvatar: TextView = itemView.findViewById(R.id.tvUserAvatar)

        init {
            tvSectionTitle.typeface = typography.displaySemibold
            tvClock.typeface = typography.displaySemibold
            tvClock.fontFeatureSettings = "tnum"
            tvUserName.typeface = typography.medium
            tvUserAvatar.typeface = typography.semibold
        }

        fun bind(clock: String) {
            tvClock.text = clock
            tvSectionTitle.text = if (continueItems.isNotEmpty()) "繼續觀看" else ""
            tvClock.textSize = 16f * textScale
            tvSectionTitle.textSize = 20f * textScale
            if (userNameText.isNotEmpty()) {
                tvUserAvatar.text = userNameText.first().uppercaseChar().toString()
            } else {
                tvUserAvatar.text = "TV"
            }
        }
    }

    inner class ContinueRowViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val rvContinue: RecyclerView = itemView.findViewById(R.id.rvContinueWatching)
        private val adapter = ContinueCardAdapter()

        init {
            rvContinue.layoutManager = LinearLayoutManager(itemView.context, LinearLayoutManager.HORIZONTAL, false)
            rvContinue.setHasFixedSize(true)
            rvContinue.setItemViewCacheSize(8)
            rvContinue.adapter = adapter
        }

        fun bind(items: List<ContinueItem>) {
            adapter.submit(items)
        }
    }

    inner class ContinueCardAdapter : RecyclerView.Adapter<ContinueCardAdapter.CWViewHolder>() {
        private var items: List<ContinueItem> = emptyList()

        fun submit(newItems: List<ContinueItem>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CWViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_continue_card, parent, false)
            val density = parent.resources.displayMetrics.density
            val measured = parent.measuredWidth - parent.paddingLeft - parent.paddingRight
            val avail = if (measured > 0) {
                measured
            } else {
                parent.resources.displayMetrics.widthPixels - (104 * density).toInt()
            }
            val cwWidth = avail / 2
            val innerW = (cwWidth - (20 * density).toInt()).coerceAtLeast(120)
            val exact16x9H = (innerW * 10) / 21
            v.layoutParams = RecyclerView.LayoutParams(cwWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
            val container = v.findViewById<FrameLayout>(R.id.cwCardContainer)
            container.layoutParams = container.layoutParams.apply {
                height = exact16x9H
            }
            return CWViewHolder(v)
        }

        override fun onBindViewHolder(holder: CWViewHolder, position: Int) = holder.bind(items[position])
        override fun getItemCount(): Int = items.size

        inner class CWViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val cardContainer: FrameLayout = itemView.findViewById(R.id.cwCardContainer)
            private val ivImage: ImageView = itemView.findViewById(R.id.ivCwImage)
            private val scrim: View = itemView.findViewById(R.id.cwScrim)
            private val tvTitle: TextView = itemView.findViewById(R.id.tvCwTitle)
            private val tvSubtitle: TextView = itemView.findViewById(R.id.tvCwSubtitle)
            private val glassSheen: View = itemView.findViewById(R.id.cwGlassSheen)
            private val focusBorder: View = itemView.findViewById(R.id.cwFocusBorder)

            private val radiusPx = 16f * itemView.resources.displayMetrics.density
            private val sheenDrawable = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#18FFFFFF"), Color.parseColor("#00FFFFFF"), Color.parseColor("#0DFFFFFF"))
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setStroke((1f * itemView.resources.displayMetrics.density).toInt(), Color.parseColor("#30FFFFFF"))
            }
            private val borderDrawable = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(Color.TRANSPARENT)
                setStroke((1f * itemView.resources.displayMetrics.density).toInt(), Color.parseColor("#4DFFFFFF"))
            }

            init {
                cardContainer.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                    }
                }
                cardContainer.clipToOutline = true
                glassSheen.background = sheenDrawable
                scrim.background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.TRANSPARENT, Color.parseColor("#D9000000"))
                )
                focusBorder.background = borderDrawable
                tvTitle.typeface = typography.semibold
                tvSubtitle.typeface = typography.regular
            }

            fun bind(item: ContinueItem) {
                ivImage.setImageDrawable(item.poster ?: item.fallbackIcon)
                tvTitle.text = item.title
                tvSubtitle.text = item.subtitle
                tvTitle.textSize = 14f * textScale
                tvSubtitle.textSize = 11f * textScale

                itemView.setOnClickListener { onContinueClick?.invoke(item) }
                cardContainer.elevation = 0f
                cardContainer.translationZ = 0f
                itemView.translationZ = 0f
                itemView.outlineAmbientShadowColor = Color.TRANSPARENT
                itemView.outlineSpotShadowColor = Color.TRANSPARENT
                cardContainer.outlineAmbientShadowColor = Color.TRANSPARENT
                cardContainer.outlineSpotShadowColor = Color.TRANSPARENT
                itemView.setOnFocusChangeListener { v, hasFocus ->
                    v.animate().cancel()
                    focusBorder.animate().cancel()
                    v.animate()
                        .scaleX(if (hasFocus) 1.08f else 1.0f)
                        .scaleY(if (hasFocus) 1.08f else 1.0f)
                        .setDuration(110)
                        .setInterpolator(DecelerateInterpolator())
                        .withLayer()
                        .start()
                    v.translationZ = if (hasFocus) 16f else 0f
                    focusBorder.animate().alpha(if (hasFocus) 1f else 0f).setDuration(90).start()
                    if (hasFocus) onContinueFocused?.invoke(item)
                }
            }
        }
    }

    inner class TopShelfViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val rvTopShelf: RecyclerView = itemView.findViewById(R.id.rvTopShelf)
        private val shelfAdapter = AppCardAdapter(
            typography = typography,
            isTopShelf = true,
            onClick = onClick,
            onLongClick = onLongClick
        )

        init {
            rvTopShelf.layoutManager = LinearLayoutManager(itemView.context, LinearLayoutManager.HORIZONTAL, false)
            rvTopShelf.setHasFixedSize(true)
            rvTopShelf.setItemViewCacheSize(6)
            rvTopShelf.adapter = shelfAdapter
        }

        fun bind(items: List<AppItem>) {
            shelfAdapter.submitList(items)
        }
    }

    inner class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val cardContainer: FrameLayout = itemView.findViewById(R.id.cardContainer)
        private val ivBanner: ImageView = itemView.findViewById(R.id.ivBanner)
        private val ivIcon: ImageView = itemView.findViewById(R.id.ivIcon)
        private val glassSheen: View = itemView.findViewById(R.id.glassSheen)
        private val focusBorder: View = itemView.findViewById(R.id.focusBorder)
        private val tvLabel: TextView = itemView.findViewById(R.id.tvLabel)

        private val radiusPx = 16f * itemView.resources.displayMetrics.density
        private val sheenDrawable = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#18FFFFFF"), Color.parseColor("#00FFFFFF"), Color.parseColor("#0DFFFFFF"))
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setStroke((1f * itemView.resources.displayMetrics.density).toInt(), Color.parseColor("#30FFFFFF"))
        }
        private val borderDrawable = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#38FFFFFF"), Color.parseColor("#0DFFFFFF"))
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setStroke((1f * itemView.resources.displayMetrics.density).toInt(), Color.parseColor("#4DFFFFFF"))
        }

        init {
            cardContainer.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                }
            }
            cardContainer.clipToOutline = true
            glassSheen.background = sheenDrawable
            focusBorder.background = borderDrawable
            tvLabel.typeface = typography.medium
            if (isTopShelf) {
                tvLabel.visibility = View.GONE
            }
        }

        fun bind(item: AppItem) {
            tvLabel.text = item.label
            tvLabel.textSize = 13f * textScale
            tvLabel.alpha = 0f

            if (item.banner != null) {
                ivBanner.visibility = View.VISIBLE
                ivIcon.visibility = View.GONE
                ivBanner.setImageDrawable(item.banner)
            } else {
                ivBanner.visibility = View.GONE
                ivIcon.visibility = View.VISIBLE
                ivIcon.setImageDrawable(item.icon)
            }

            itemView.setOnClickListener { onClick(item) }
            itemView.setOnLongClickListener {
                onLongClick(item)
                true
            }

            itemView.translationZ = 0f
            cardContainer.elevation = 0f
            cardContainer.translationZ = 0f
            itemView.outlineAmbientShadowColor = Color.TRANSPARENT
            itemView.outlineSpotShadowColor = Color.TRANSPARENT
            cardContainer.outlineAmbientShadowColor = Color.TRANSPARENT
            cardContainer.outlineSpotShadowColor = Color.TRANSPARENT
            itemView.setOnFocusChangeListener { v, hasFocus ->
                v.animate().cancel()
                focusBorder.animate().cancel()
                val targetScale = if (hasFocus) 1.15f else 1.0f
                v.animate()
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .setDuration(110)
                    .setInterpolator(DecelerateInterpolator())
                    .withLayer()
                    .start()

                v.translationZ = if (hasFocus) 20f else 0f
                focusBorder.animate()
                    .alpha(if (hasFocus) 1f else 0f)
                    .setDuration(90)
                    .start()

                if (!isTopShelf) {
                    tvLabel.animate()
                        .alpha(if (hasFocus) 1f else 0f)
                        .setDuration(120)
                        .start()
                    tvLabel.setTextColor(if (hasFocus) Color.WHITE else Color.parseColor("#8E8E93"))
                    tvLabel.typeface = if (hasFocus) typography.semibold else typography.medium
                }
            }
        }
    }
}
