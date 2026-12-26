package de.tum.informatics.www1.artemis.native_app.feature.iris

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.feature.iris.ask.AskIrisViewModel
import de.tum.informatics.www1.artemis.native_app.feature.iris.chat.IrisChatViewModel
import de.tum.informatics.www1.artemis.native_app.feature.iris.context.IrisContextViewModel
import de.tum.informatics.www1.artemis.native_app.feature.iris.list.IrisSessionListViewModel
import de.tum.informatics.www1.artemis.native_app.feature.iris.service.IrisService
import de.tum.informatics.www1.artemis.native_app.feature.iris.service.IrisServiceImpl
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val irisModule = module {
    single<IrisService> { IrisServiceImpl(get(), get(), get()) }

    viewModel { params ->
        IrisSessionListViewModel(
            courseId = params[0],
            irisService = get(),
            accountDataService = get()
        )
    }

    viewModel { params ->
        AskIrisViewModel(
            courseId = params[0],
            context = params[1],
            courseService = get(),
            accountDataService = get(),
            irisService = get()
        )
    }

    viewModel { params -> IrisContextViewModel(courseId = params[0], courseService = get()) }

    viewModel { params ->
        val sessionGate = get<SessionGate>()
        IrisChatViewModel(
            courseId = params[0],
            sessionId = params[1],
            initialContext = params[2],
            irisService = get(),
            savedStateHandle = get(),
            awaitUserSession = {
                sessionGate.awaitSnapshot()?.token?.let { token ->
                    IrisUserSession(owner = "${token.serverUrl} ${token.loginName}") { sessionGate.isCurrent(token) }
                }
            }
        )
    }
}
