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

package com.laotoua.dawnislandk.data.local.dao

import androidx.lifecycle.LiveData
import androidx.room.*
import com.laotoua.dawnislandk.DawnApp
import com.laotoua.dawnislandk.data.local.entity.BrowsingHistory
import com.laotoua.dawnislandk.data.local.entity.BrowsingHistoryAndPost
import com.laotoua.dawnislandk.data.local.entity.BrowsingHistorySearchResult
import java.time.LocalDateTime

@Dao
interface BrowsingHistoryDao {
    @Transaction
    @Query("SELECT * From BrowsingHistory WHERE domain = :domain ORDER BY browsedDateTime DESC")
    fun getAllBrowsingHistoryAndPost(domain: String = DawnApp.currentDomain): LiveData<List<BrowsingHistoryAndPost>>

    @Transaction
    @Query("SELECT * From BrowsingHistory WHERE domain = :domain AND browsedDateTime>=date(:startDate) AND browsedDateTime<date(:endDate, '+1 day') ORDER BY browsedDateTime DESC")
    fun getAllBrowsingHistoryAndPostInDateRange(
        startDate: LocalDateTime,
        endDate: LocalDateTime,
        domain: String = DawnApp.currentDomain
    ): LiveData<List<BrowsingHistoryAndPost>>

    @Transaction
    @Query(
        """SELECT
            BH.browsedDateTime,
            BH.postId,
            BH.postFid,
            BH.pages,
            BH.domain,
            BH.id,
            Post.id AS post_id,
            Post.fid AS post_fid,
            Post.img AS post_img,
            Post.ext AS post_ext,
            Post.now AS post_now,
            Post.userHash AS post_userHash,
            Post.name AS post_name,
            Post.email AS post_email,
            Post.title AS post_title,
            Post.content AS post_content,
            Post.sage AS post_sage,
            Post.admin AS post_admin,
            Post.status AS post_status,
            Post.replyCount AS post_replyCount,
            Post.domain AS post_domain,
            Post.lastUpdatedAt AS post_lastUpdatedAt,
            CASE WHEN :query = '' THEN NULL ELSE (
                SELECT MIN(CommentHit.page) FROM Comment AS CommentHit
                WHERE CommentHit.domain = BH.domain
                AND CommentHit.parentId = BH.postId
                AND INSTR(',' || REPLACE(BH.pages, ' ', '') || ',', ',' || CommentHit.page || ',') > 0
                AND (
                    CommentHit.title LIKE '%' || :query || '%'
                    OR CommentHit.name LIKE '%' || :query || '%'
                    OR CommentHit.content LIKE '%' || :query || '%'
                )
            ) END AS hitPage
            FROM BrowsingHistory AS BH
            LEFT JOIN Post ON Post.id = BH.postId AND Post.domain = BH.domain
            WHERE BH.domain = :domain
            AND BH.browsedDateTime>=date(:startDate)
            AND BH.browsedDateTime<date(:endDate, '+1 day')
            AND (:forumId IS NULL OR BH.postFid = :forumId)
            AND (
                :query = ''
                OR (
                    Post.id IS NOT NULL
                    AND (
                        Post.title LIKE '%' || :query || '%'
                        OR Post.name LIKE '%' || :query || '%'
                        OR Post.content LIKE '%' || :query || '%'
                   )
                )
                OR EXISTS(
                    SELECT 1 FROM Comment AS CommentMatch
                    WHERE CommentMatch.domain = BH.domain
                    AND CommentMatch.parentId = BH.postId
                    AND INSTR(',' || REPLACE(BH.pages, ' ', '') || ',', ',' || CommentMatch.page || ',') > 0
                    AND (
                        CommentMatch.title LIKE '%' || :query || '%'
                        OR CommentMatch.name LIKE '%' || :query || '%'
                        OR CommentMatch.content LIKE '%' || :query || '%'
                    )
                )
            )
            ORDER BY BH.browsedDateTime DESC"""
    )
    fun searchBrowsingHistoryAndPostInDateRange(
        startDate: LocalDateTime,
        endDate: LocalDateTime,
        query: String,
        forumId: String?,
        domain: String = DawnApp.currentDomain
    ): LiveData<List<BrowsingHistorySearchResult>>

    @Query("SELECT * From BrowsingHistory WHERE domain = :domain  ORDER BY browsedDateTime DESC")
    suspend fun getAllBrowsingHistory(domain: String = DawnApp.currentDomain): List<BrowsingHistory>

    @Query("SELECT * From BrowsingHistory WHERE domain = :domain AND date(browsedDateTime)=date(:date) ORDER BY browsedDateTime DESC")
    fun getBrowsingHistoryByDate(date: LocalDateTime, domain: String = DawnApp.currentDomain): LiveData<List<BrowsingHistory>>

    @Query("SELECT * From BrowsingHistory WHERE domain = :domain AND date(browsedDateTime)=date(:today) AND postId=:postId ORDER BY browsedDateTime DESC LIMIT 1")
    suspend fun getBrowsingHistoryByTodayAndIdSync(today: LocalDateTime, postId: String, domain: String = DawnApp.currentDomain): BrowsingHistory?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBrowsingHistory(browsingHistory: BrowsingHistory)

    suspend fun insertOrUpdateBrowsingHistory(browsingHistory: BrowsingHistory) {
        browsingHistory.browsedDateTime = LocalDateTime.now()
        val cache = getBrowsingHistoryByTodayAndIdSync(browsingHistory.browsedDateTime, browsingHistory.postId)
        if (cache != null) {
            browsingHistory.pages.apply { addAll(cache.pages) }
            browsingHistory.id = cache.id
        }
        insertBrowsingHistory(browsingHistory)
    }

    @Query("DELETE FROM BrowsingHistory")
    suspend fun nukeTable()
}
