package de.tum.informatics.www1.artemis.native_app.feature.iris

import de.tum.informatics.www1.artemis.native_app.feature.iris.service.IrisService
import de.tum.informatics.www1.artemis.native_app.feature.iris.service.IrisServiceImpl
import org.koin.dsl.module

val irisModule = module {
    single<IrisService> { IrisServiceImpl(get(), get(), get()) }
}
