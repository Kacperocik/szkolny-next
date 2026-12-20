/*
 * Copyright (c) Kuba Szczodrzyński 2020-4-10.
 */

package pl.szczodrzynski.edziennik.ui.login.viewholder

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.mikepenz.iconics.typeface.library.community.material.CommunityMaterial
import pl.szczodrzynski.edziennik.App
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.databinding.LoginChooserItemBinding
import pl.szczodrzynski.edziennik.ext.enableExpressiveCardShapeMorph
import pl.szczodrzynski.edziennik.ext.toDrawable
import pl.szczodrzynski.edziennik.ui.grades.viewholder.BindableViewHolder
import pl.szczodrzynski.edziennik.ui.login.LoginChooserAdapter
import pl.szczodrzynski.edziennik.ui.login.LoginInfo

class RegisterViewHolder(
    inflater: LayoutInflater,
    parent: ViewGroup,
    val b: LoginChooserItemBinding = LoginChooserItemBinding.inflate(inflater, parent, false)
) : RecyclerView.ViewHolder(b.root), BindableViewHolder<LoginInfo.Register, LoginChooserAdapter> {

    init {
        b.chevron.setImageDrawable(
            CommunityMaterial.Icon.cmd_chevron_down.toDrawable(b.root.context, colorAttr = android.R.attr.textColorSecondary)
        )
    }

    override fun onBind(activity: AppCompatActivity, app: App, item: LoginInfo.Register, position: Int, adapter: LoginChooserAdapter) {
        b.logo.setImageResource(item.registerLogo)
        b.name.setText(item.registerName)
        b.description.isVisible = false

        val visibleModesCount = item.loginModes.count { App.devMode || !it.isDevOnly }
        b.chevron.animate().cancel()
        if (visibleModesCount > 1) {
            b.chevron.isVisible = true
            b.chevron.rotation = if (item.state == LoginChooserAdapter.STATE_OPENED) 180f else 0f
        } else {
            b.chevron.isVisible = false
            b.chevron.rotation = 0f
        }

        b.card.enableExpressiveCardShapeMorph()
    }

    fun animateChevron(opened: Boolean) {
        b.chevron.animate().cancel()
        b.chevron.animate()
            .rotation(if (opened) 180f else 0f)
            .setDuration(200L)
            .start()
    }
}
