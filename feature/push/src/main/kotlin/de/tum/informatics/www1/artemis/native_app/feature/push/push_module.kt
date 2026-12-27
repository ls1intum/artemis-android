package de.tum.informatics.www1.artemis.native_app.feature.push

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionRestoreHook
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.ConversationNotificationRemover
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.NotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationCipher
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationHandler
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.PushNotificationCipherImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.PushNotificationConfigurationServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.PushNotificationHandlerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.UnsubscribeFromNotificationsWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.UploadPushNotificationDeviceConfigurationWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.WorkManagerPushNotificationJobService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.ConversationNotificationRemoverImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.GeneralNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.NotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mark_as_read.MarkConversationAsReadWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mute.MuteConversationWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview.IsolatedNotificationPdfPreviews
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.reply.UpdateReplyNotificationWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImageFiles
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationPdfPreviews
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ShortcutPublisher
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.NotificationSettingsService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.impl.NotificationSettingsServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.session.DataStorePushTokenJournal
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushRestoreRegistration
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushSessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushTokenJournal
import de.tum.informatics.www1.artemis.native_app.feature.push.ui.PushNotificationSettingsViewModel
import java.io.File
import org.koin.android.ext.koin.androidApplication
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

val pushModule = module {
    single<PushNotificationJobService> {
        WorkManagerPushNotificationJobService(
            androidContext()
        )
    }
    single<PushTokenJournal> { DataStorePushTokenJournal(androidContext()) }
    single(named("pushSessionEndCleanup")) {
        PushSessionEndCleanup(androidContext(), get(), get(), get(), get(), get(), get(), get())
    } bind SessionEndCleanup::class
    single(named("pushRestoreRegistration")) {
        PushRestoreRegistration(get(), get())
    } bind SessionRestoreHook::class

    single<PushNotificationConfigurationService> {
        PushNotificationConfigurationServiceImpl(androidContext(), get(), get())
    }

    single<NotificationManager> { NotificationManagerImpl(get(), get(), get()) }
    single<NotificationImages> { NotificationImages.of(sessionGate = get()) }
    // One instance each, so that the end of the session finds the files and renders of the notifications.
    single { NotificationImageFiles(File(androidContext().cacheDir, NotificationImageFiles.FOLDER)) }
    single<NotificationPdfPreviews> { IsolatedNotificationPdfPreviews.of(androidContext(), sessionGate = get()) }
    single { GeneralNotificationManager(androidContext(), sessionGate = get(), notificationImages = get()) }
    single<ShortcutPublisher> { ShortcutPublisher.system(androidContext()) }
    single<CommunicationNotificationManager> {
        CommunicationNotificationManagerImpl(
            context = androidContext(),
            dbProvider = get(),
            artemisImageProvider = get(),
            accountDataService = get(),
            sessionGate = get(),
            shortcutPublisher = get(),
            notificationImages = get(),
            imageFiles = get(),
            pdfPreviews = get()
        )
    }
    single<ConversationNotificationRemover> { ConversationNotificationRemoverImpl(get(), get()) }
    single<PushNotificationCipher> { PushNotificationCipherImpl(get()) }
    single<PushNotificationHandler> { PushNotificationHandlerImpl(androidApplication(), get()) }

    workerOf(::UploadPushNotificationDeviceConfigurationWorker)
    workerOf(::UnsubscribeFromNotificationsWorker)
    workerOf(::UpdateReplyNotificationWorker)
    workerOf(::MarkConversationAsReadWorker)
    workerOf(::MuteConversationWorker)

    single<NotificationSettingsService> {
        NotificationSettingsServiceImpl(
            get()
        )
    }
    viewModel { PushNotificationSettingsViewModel(get(), get(), get()) }}
