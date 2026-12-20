package pl.szczodrzynski.edziennik.ui.settings.contributors

import android.os.Bundle
import androidx.core.os.BundleCompat
import androidx.recyclerview.widget.LinearLayoutManager
import pl.szczodrzynski.edziennik.MainActivity
import pl.szczodrzynski.edziennik.data.api.szkolny.response.ContributorsResponse
import pl.szczodrzynski.edziennik.databinding.ContributorsListFragmentBinding
import pl.szczodrzynski.edziennik.ui.base.fragment.BaseFragment
import pl.szczodrzynski.edziennik.utils.SimpleDividerItemDecoration

class ContributorsListFragment : BaseFragment<ContributorsListFragmentBinding, MainActivity>(
    inflater = ContributorsListFragmentBinding::inflate,
) {

    override suspend fun onViewReady(savedInstanceState: Bundle?) {
        val contributors = BundleCompat
            .getParcelableArray(requireArguments(), "items", ContributorsResponse.Item::class.java)
            .orEmpty()
            .filterIsInstance<ContributorsResponse.Item>()
        val quantityPluralRes = requireArguments().getInt("quantityPluralRes")

        val adapter = ContributorsAdapter(activity, contributors, quantityPluralRes)
        b.list.adapter = adapter
        b.list.apply {
            setHasFixedSize(true)
            layoutManager = LinearLayoutManager(context)
            addItemDecoration(SimpleDividerItemDecoration(context))
        }
    }
}
