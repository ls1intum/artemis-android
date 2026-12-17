package de.tum.informatics.www1.artemis.native_app.feature.search

import de.tum.informatics.www1.artemis.native_app.feature.search.service.SearchService
import de.tum.informatics.www1.artemis.native_app.feature.search.service.impl.SearchServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.SearchViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val searchModule = module {
    single<SearchService> { SearchServiceImpl(get(), get()) }

    viewModel { params ->
        SearchViewModel(params.get(), get())
    }
}
