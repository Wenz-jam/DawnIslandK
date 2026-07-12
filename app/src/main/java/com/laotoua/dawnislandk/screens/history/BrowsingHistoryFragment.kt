/*
 *  Copyright 2020 Fishballzzz
 *  *
 *  * Licensed under the Apache License, Version 2.0 (the "License");
 *  * you may not use this file except in compliance with the License.
 *  * You may obtain a copy of the License at
 *  *
 *  *     http://www.apache.org/licenses/LICENSE-2.0
 *  *
 *  * Unless required by applicable law or agreed to in writing, software
 *  * distributed under the License is distributed on an "AS IS" BASIS,
 *  * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  * See the License for the specific language governing permissions and
 *  * limitations under the License.
 *
 */

package com.laotoua.dawnislandk.screens.history

import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import androidx.core.view.MenuProvider
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.datetime.datePicker
import com.afollestad.materialdialogs.lifecycle.lifecycleOwner
import com.afollestad.materialdialogs.list.listItemsSingleChoice
import com.chad.library.adapter.base.binder.QuickItemBinder
import com.chad.library.adapter.base.util.getItemView
import com.chad.library.adapter.base.viewholder.BaseViewHolder
import com.google.android.material.card.MaterialCardView
import com.laotoua.dawnislandk.DawnApp
import com.laotoua.dawnislandk.MainNavDirections
import com.laotoua.dawnislandk.R
import com.laotoua.dawnislandk.data.local.entity.Post
import com.laotoua.dawnislandk.databinding.FragmentHistoryBrowsingBinding
import com.laotoua.dawnislandk.screens.SharedViewModel
import com.laotoua.dawnislandk.screens.adapters.*
import com.laotoua.dawnislandk.screens.posts.PostCardFactory
import com.laotoua.dawnislandk.screens.util.Layout
import com.laotoua.dawnislandk.screens.util.Layout.toast
import com.laotoua.dawnislandk.screens.widgets.BaseNavFragment
import com.laotoua.dawnislandk.screens.widgets.popups.ImageViewerPopup
import com.laotoua.dawnislandk.util.ReadableTime
import com.lxj.xpopup.XPopup
import timber.log.Timber
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.*

class BrowsingHistoryFragment : BaseNavFragment() {

    companion object {
        fun newInstance() = BrowsingHistoryFragment()
    }

    private var binding: FragmentHistoryBrowsingBinding? = null

    private var mAdapter: QuickMultiBinder? = null

    private var viewCaching = false
    private var searchMode = false

    private val viewModel: BrowsingHistoryViewModel by viewModels { viewModelFactory }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        if (mAdapter == null) {
            mAdapter = QuickMultiBinder(sharedVM).apply {
                addItemBinder(DateStringBinder(), DateStringDiffer())
                addItemBinder(HistoryPostBinder(sharedVM).apply {
                    addChildClickViewIds(R.id.attachedImage)
                }, HistoryPostDiffer())
            }
        }
        if (binding != null) {
            Timber.d("Fragment View Reusing!")
        } else {
            Timber.d("Fragment View Created")
            binding = FragmentHistoryBrowsingBinding.inflate(inflater, container, false)

            binding!!.recyclerView.apply {
                setHasFixedSize(true)
                layoutManager = LinearLayoutManager(context)
                adapter = mAdapter
            }

            setupFilterToolbar()
        }


        sharedVM.currentDomain.observe(viewLifecycleOwner) {
            viewModel.changeDomain(it)
            updateForumFilterText()
        }

        viewModel.browsingHistoryList.observe(viewLifecycleOwner) { list ->
            if (mAdapter == null || binding == null) return@observe
            if (list.isEmpty()) {
                mAdapter?.showNoData()
                return@observe
            }
            var lastDate: String? = null
            val data: MutableList<Any> = ArrayList()
            list.forEach {
                val dateString = ReadableTime.getDateString(
                    it.browsingHistory.browsedDateTime
                )
                if (lastDate == null || dateString != lastDate) {
                    data.add(dateString)
                }
                val post = it.post
                if (post != null) {
                    data.add(BrowsingHistoryPostItem(it.browsingHistory.id, post, it.hitPage))
                    lastDate = dateString
                }
            }
            mAdapter?.setDiffNewData(data)
            mAdapter?.setFooterView(
                layoutInflater.inflate(
                    R.layout.view_no_more_data,
                    binding!!.recyclerView,
                    false
                )
            )
            Timber.i("${this.javaClass.simpleName} Adapter will have ${data.size} items")
        }

        viewCaching = false
        return binding!!.root
    }

    private fun setupFilterToolbar() {
        binding?.run {
            updateDateTexts()
            historySearchInputText.setText(viewModel.queryText)
            searchMode = viewModel.queryText.isNotBlank() || viewModel.selectedFid != null
            updateSearchMode()
            updateForumFilterText()

            startDate.setOnClickListener { showStartDatePicker() }
            searchStartDate.setOnClickListener { showStartDatePicker() }
            endDate.setOnClickListener { showEndDatePicker() }
            searchEndDate.setOnClickListener { showEndDatePicker() }

            confirmDate.setOnClickListener { submitDateFilter() }
            historySearchConfirm.setOnClickListener { submitHistorySearch() }
            closeSearch.setOnClickListener { exitSearchMode() }
            searchForum.setOnClickListener { showForumFilterDialog() }
            historySearchInputText.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    submitHistorySearch()
                    true
                } else {
                    false
                }
            }
        }
    }

    private fun showStartDatePicker() {
        if (activity == null || !isAdded) return
        MaterialDialog(requireContext()).show {
            lifecycleOwner(this@BrowsingHistoryFragment)
            datePicker(currentDate = ReadableTime.localDateTimeToCalendarDate(viewModel.startDate)) { _, date ->
                setStartDate(date)
            }
        }
    }

    private fun showEndDatePicker() {
        if (activity == null || !isAdded) return
        MaterialDialog(requireContext()).show {
            lifecycleOwner(this@BrowsingHistoryFragment)
            datePicker(currentDate = ReadableTime.localDateTimeToCalendarDate(viewModel.endDate)) { _, date ->
                setEndDate(date)
            }
        }
    }

    private fun submitDateFilter() {
        if (activity == null || !isAdded) return
        if (isDateRangeValid()) {
            viewModel.searchByDate()
            binding?.recyclerView?.scrollToPosition(0)
        } else {
            toast(R.string.data_range_selection_error)
        }
    }

    private fun submitHistorySearch() {
        if (activity == null || !isAdded) return
        if (isDateRangeValid()) {
            val query = binding?.historySearchInputText?.text?.toString().orEmpty()
            viewModel.searchByDate(query, viewModel.selectedFid)
            binding?.recyclerView?.scrollToPosition(0)
        } else {
            toast(R.string.data_range_selection_error)
        }
    }

    private fun enterSearchMode() {
        searchMode = true
        updateSearchMode()
        binding?.historySearchInputText?.post {
            binding?.historySearchInputText?.requestFocus()
        }
    }

    private fun exitSearchMode() {
        searchMode = false
        binding?.historySearchInputText?.setText("")
        viewModel.clearSearch()
        updateSearchMode()
        updateForumFilterText()
        binding?.recyclerView?.scrollToPosition(0)
    }

    private fun showForumFilterDialog() {
        if (activity == null || !isAdded) return
        val forums = sharedVM.forumNameMapping.entries.sortedBy { it.value }
        val forumIds = listOf<String?>(null) + forums.map { it.key }
        val forumNames = listOf(getString(R.string.all_forums)) + forums.map { it.value }
        val selectedIndex = forumIds.indexOf(viewModel.selectedFid).coerceAtLeast(0)

        MaterialDialog(requireContext()).show {
            lifecycleOwner(this@BrowsingHistoryFragment)
            title(R.string.select_filter_forum)
            listItemsSingleChoice(items = forumNames, initialSelection = selectedIndex) { _, index, _ ->
                val query = binding?.historySearchInputText?.text?.toString().orEmpty()
                viewModel.searchByDate(query, forumIds[index])
                updateForumFilterText()
                binding?.recyclerView?.scrollToPosition(0)
            }
        }
    }

    private fun updateSearchMode() {
        binding?.run {
            dateRangeToolbar.visibility = if (searchMode) View.GONE else View.VISIBLE
            searchToolbar.visibility = if (searchMode) View.VISIBLE else View.GONE
            if (historySearchInputText.text?.toString().orEmpty() != viewModel.queryText) {
                historySearchInputText.setText(viewModel.queryText)
                historySearchInputText.setSelection(viewModel.queryText.length)
            }
            updateDateTexts()
        }
    }

    private fun updateDateTexts() {
        binding?.startDate?.text = ReadableTime.getDateString(viewModel.startDate)
        binding?.endDate?.text = ReadableTime.getDateString(viewModel.endDate)
        binding?.searchStartDate?.text = ReadableTime.getDateString(viewModel.startDate)
        binding?.searchEndDate?.text = ReadableTime.getDateString(viewModel.endDate)
    }

    private fun updateForumFilterText() {
        val forumName = viewModel.selectedFid?.let { sharedVM.getForumOrTimelineDisplayName(it) }
            ?: getString(R.string.all_forums)
        binding?.searchForum?.text = forumName
    }

    private fun isDateRangeValid(): Boolean =
        !viewModel.startDate.toLocalDate().isAfter(viewModel.endDate.toLocalDate())

    private fun setStartDate(date: Calendar) {
        viewModel.startDate = LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault())
        updateDateTexts()
    }

    private fun setEndDate(date: Calendar) {
        viewModel.endDate = LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault())
        updateDateTexts()
    }

    private class DateStringBinder : QuickItemBinder<String>() {
        override fun convert(holder: BaseViewHolder, data: String) {
            holder.setText(R.id.text, data)
        }

        override fun getLayoutId(): Int = R.layout.list_item_simple_text
    }

    data class BrowsingHistoryPostItem(
        val historyId: Int,
        val post: Post,
        val hitPage: Int?
    )

    inner class HistoryPostBinder(private val sharedViewModel: SharedViewModel) : QuickItemBinder<BrowsingHistoryPostItem>() {
        override fun convert(holder: BaseViewHolder, data: BrowsingHistoryPostItem) {
            val post = data.post
            holder.convertUserHash(post.userHash, post.admin)
                .convertTitleAndName(post.getSimplifiedTitle(), post.getSimplifiedName())
                .convertRefId(context, post.id)
                .convertTimeStamp(post.now)
                .convertForumAndReplyCount(
                    post.replyCount,
                    sharedViewModel.getForumOrTimelineDisplayName(post.fid)
                )
                .convertSage(post.sage, post.isStickyTopBanner())
                .convertImage(post.getImgUrl())
                .convertContent(context, post.content)
        }

        override fun getLayoutId(): Int = R.layout.list_item_post

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BaseViewHolder {
            val view = parent.getItemView(getLayoutId()).applyTextSizeAndLetterSpacing()
            PostCardFactory.applySettings(view as MaterialCardView)
            return BaseViewHolder(view)
        }

        override fun onClick(holder: BaseViewHolder, view: View, data: BrowsingHistoryPostItem, position: Int) {
            if (activity == null || !isAdded) return
            viewCaching = DawnApp.applicationDataStore.getViewCaching()
            val navAction = MainNavDirections.actionGlobalCommentsFragment(data.post.id, data.post.fid)
            data.hitPage?.let { navAction.targetPage = it }
            findNavController().navigate(navAction)
        }

        override fun onChildClick(holder: BaseViewHolder, view: View, data: BrowsingHistoryPostItem, position: Int) {
            if (activity == null || !isAdded) return
            if (view.id == R.id.attachedImage) {
                val viewerPopup = ImageViewerPopup(context)
                viewerPopup.setSingleSrcView(view as ImageView?, data.post)
                XPopup.Builder(context)
                    .isDestroyOnDismiss(true)
                    .asCustom(viewerPopup)
                    .show()
            }
        }
    }

    private class HistoryPostDiffer : DiffUtil.ItemCallback<BrowsingHistoryPostItem>() {
        override fun areItemsTheSame(oldItem: BrowsingHistoryPostItem, newItem: BrowsingHistoryPostItem): Boolean {
            return oldItem.historyId == newItem.historyId
        }

        override fun areContentsTheSame(oldItem: BrowsingHistoryPostItem, newItem: BrowsingHistoryPostItem): Boolean {
            return oldItem.post == newItem.post && oldItem.hitPage == newItem.hitPage
        }
    }

    private class DateStringDiffer : DiffUtil.ItemCallback<String>() {
        override fun areItemsTheSame(oldItem: String, newItem: String): Boolean {
            return oldItem == newItem
        }

        override fun areContentsTheSame(oldItem: String, newItem: String): Boolean {
            return true
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                menuInflater.inflate(R.menu.menu_fragment_browsing_history, menu)
            }

            override fun onPrepareMenu(menu: Menu) {
                context?.let {
                    menu.findItem(R.id.searchBrowsingHistory)?.icon?.setTint(Layout.getThemeInverseColor(it))
                }
                super.onPrepareMenu(menu)
            }

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                return when (menuItem.itemId) {
                    R.id.searchBrowsingHistory -> {
                        enterSearchMode()
                        true
                    }
                    else -> false
                }
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        if (!viewCaching) {
            mAdapter = null
            binding = null
        }
        Timber.d("Fragment View Destroyed ${binding == null}")
    }
}
