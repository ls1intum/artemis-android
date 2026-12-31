package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker.emojiPickerModule
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.saved_posts.saved_posts_module
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.impl.CreatePostServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.network.MetisModificationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.network.impl.MetisModificationServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.MetisStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.ReplyTextStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.impl.MetisStorageServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.impl.ReplyTextStorageServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.session.MetisSessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network.MetisService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network.MetisServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.ConversationViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker.SharePickerConversationsViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker.SharePickerRequestViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.CreateClientSidePostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.SendConversationPostWorker
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

val conversationModule = module {
    includes(emojiPickerModule, saved_posts_module)

    single<MetisService> { MetisServiceImpl(get()) }
    single<MetisModificationService> { MetisModificationServiceImpl(get()) }

    single<MetisStorageService> { MetisStorageServiceImpl(get(), get()) }
    single<ReplyTextStorageService> { ReplyTextStorageServiceImpl(androidContext(), get()) }

    single<CreatePostService> { CreatePostServiceImpl(androidContext(), get()) }

    single { PendingConversationShares() }

    viewModel { params -> SharePickerRequestViewModel(params[0], get(), get(), get()) }
    viewModel { params -> SharePickerConversationsViewModel(params[0], get(), get(), get(), get()) }

    workerOf(::SendConversationPostWorker)
    workerOf(::CreateClientSidePostWorker)

    single(named("metisSessionEndCleanup")) {
        MetisSessionEndCleanup(androidContext(), get(), get())
    } bind SessionEndCleanup::class

    viewModel { params ->
        ConversationViewModel(
            params[0],
            params[1],
            params[2],
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            androidContext()
        )
    }
}