package de.tum.informatics.www1.artemis.native_app.feature.metistest

import android.annotation.SuppressLint
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.testing.asSnapshot

/**
 * Loads all items page by page.
 *
 * [createPagingSource] has to create a new [PagingSource] on every call: a change in the database invalidates the
 * current one, and the [Pager] then fails if it is given the same instance again.
 */
@SuppressLint("VisibleForTests")
suspend fun <T : Any> loadAsList(
    config: PagingConfig = PagingConfig(pageSize = 10),
    createPagingSource: () -> PagingSource<Int, T>
): List<T> {
    return Pager(config, pagingSourceFactory = createPagingSource).flow.asSnapshot {
        scrollTo(50)
    }
}
