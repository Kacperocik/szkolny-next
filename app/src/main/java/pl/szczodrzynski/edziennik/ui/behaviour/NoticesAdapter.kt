package pl.szczodrzynski.edziennik.ui.behaviour

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.ShapeAppearanceModel
import com.mikepenz.iconics.typeface.library.community.material.CommunityMaterial
import eu.szkolny.font.SzkolnyFont
import pl.szczodrzynski.edziennik.App
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.data.db.entity.Notice
import pl.szczodrzynski.edziennik.data.db.full.NoticeFull
import pl.szczodrzynski.edziennik.ext.enableExpressiveCardShapeMorph
import pl.szczodrzynski.edziennik.ext.resolveAttr
import pl.szczodrzynski.edziennik.ext.resolveColor
import pl.szczodrzynski.edziennik.ext.toDrawable
import pl.szczodrzynski.edziennik.utils.BetterLink
import pl.szczodrzynski.edziennik.utils.Utils.bs
import pl.szczodrzynski.edziennik.utils.models.Date
import pl.szczodrzynski.navlib.enableExpressiveImageShapeMorph

class NoticesAdapter//getting the context and product list with constructor
(private val context: Context, var noticeList: List<NoticeFull>) : RecyclerView.Adapter<NoticesAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        //inflating and returning our view holder
        val inflater = LayoutInflater.from(parent.context)
        val view = inflater.inflate(R.layout.row_notices_item, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val app = context.applicationContext as App

        val isFirst = position == 0
        val isLast = position == itemCount - 1

        val shapeOverlay = when {
            isFirst && isLast -> R.style.ShapeAppearance_Material3_Corner_GroupSingle
            isFirst -> R.style.ShapeAppearance_Material3_Corner_GroupTop
            isLast -> R.style.ShapeAppearance_Material3_Corner_GroupBottom
            else -> R.style.ShapeAppearance_Material3_Corner_GroupMiddle
        }
        holder.noticesItemCard.shapeAppearanceModel = ShapeAppearanceModel.builder(context, shapeOverlay, 0).build()
        holder.noticesItemCard.enableExpressiveCardShapeMorph()

        val notice = noticeList[position]

        if (app.data.uiConfig.enableNoticePoints && false) {
            holder.noticesItemReason.text = bs(null, notice.category, "\n") + notice.text
            holder.noticesItemTeacherName.text = app.getString(R.string.notices_points_format, notice.teacherName, if (notice.points ?: 0f > 0) "+" + notice.points else notice.points)
        } else {
            holder.noticesItemReason.text = notice.text
            holder.noticesItemTeacherName.text = notice.teacherName
        }
        holder.noticesItemAddedDate.text = Date.fromMillis(notice.addedDate).formattedString
        holder.noticesItemTeacherName.isVisible = !notice.teacherName.isNullOrBlank()

        if (notice.type == Notice.TYPE_POSITIVE) {
            holder.noticesItemType.setImageDrawable(
                CommunityMaterial.Icon3.cmd_plus_circle_outline
                    .toDrawable(
                        context = context,
                        colorInt = MaterialColors.harmonizeWithPrimary(
                            context,
                            R.color.md_green_600.resolveColor(context)
                        ),
                        sizeDp = 28
                    )
            )
        } else if (notice.type == Notice.TYPE_NEGATIVE) {
            holder.noticesItemType.setImageDrawable(
                CommunityMaterial.Icon.cmd_alert_decagram_outline
                    .toDrawable(
                        context = context,
                        colorInt = MaterialColors.harmonizeWithPrimary(
                            context,
                            R.color.md_red_600.resolveColor(context)
                        ),
                        sizeDp = 28,
                    )
            )
        } else {
            holder.noticesItemType.setImageDrawable(
                SzkolnyFont.Icon.szf_message_processing_outline
                    .toDrawable(
                        context = context,
                        colorInt = MaterialColors.harmonizeWithPrimary(
                            context,
                            R.color.md_blue_500.resolveColor(context)
                        ),
                        sizeDp = 28,
                    )
            )
        }

        if (!notice.seen) {
            holder.noticesItemReason.background = ContextCompat.getDrawable(context, R.drawable.bg_rounded_8dp)
            when {
                notice.type == Notice.TYPE_POSITIVE -> holder.noticesItemReason.background?.colorFilter = PorterDuffColorFilter(0x692196f3, PorterDuff.Mode.MULTIPLY)
                notice.type == Notice.TYPE_NEGATIVE -> holder.noticesItemReason.background?.colorFilter = PorterDuffColorFilter(0x692196f3, PorterDuff.Mode.MULTIPLY)
                else -> holder.noticesItemReason.background?.colorFilter = PorterDuffColorFilter(0x692196f3, PorterDuff.Mode.MULTIPLY)
            }
            notice.seen = true
            app.launch(Dispatchers.IO) { app.db.metadataDao().setSeen(notice.profileId, notice, true) }
        } else {
            holder.noticesItemReason.background = null
        }

        BetterLink.attach(holder.noticesItemReason)

        notice.teacherName?.let { name ->
            BetterLink.attach(holder.noticesItemTeacherName, teachers = mapOf(
                notice.teacherId to name
            ))
        }
    }

    override fun getItemCount(): Int {
        return noticeList.size
    }

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        var noticesItemCard: MaterialCardView = itemView.findViewById(R.id.noticesItemCard)
        var noticesItemType: ImageView = itemView.findViewById(R.id.noticesItemType)
        var noticesItemReason: TextView = itemView.findViewById(R.id.noticesItemReason)
        var noticesItemTeacherName: TextView = itemView.findViewById(R.id.noticesItemTeacherName)
        var noticesItemAddedDate: TextView = itemView.findViewById(R.id.noticesItemAddedDate)
    }
}
