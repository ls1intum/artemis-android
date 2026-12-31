package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview

import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import java.util.concurrent.Executor

/**
 * Starts the workers that render previews of pdfs, see [PdfPreviewService].
 */
internal interface PdfPreviewWorkers {

    /**
     * Binds a new worker. Every [instanceName] is a process of its own.
     * @return false if the worker could not be bound, [unbind] must be called anyway.
     */
    fun bind(instanceName: String, executor: Executor, connection: ServiceConnection): Boolean

    fun unbind(connection: ServiceConnection)

    companion object {

        /**
         * @param service the service to bind, [PdfPreviewService] or a service that renders like it.
         */
        fun isolated(
            context: Context,
            service: Class<out PdfPreviewService> = PdfPreviewService::class.java
        ): PdfPreviewWorkers = object : PdfPreviewWorkers {
            override fun bind(instanceName: String, executor: Executor, connection: ServiceConnection): Boolean = try {
                context.bindIsolatedService(Intent(context, service), Context.BIND_AUTO_CREATE, instanceName, executor, connection)
            } catch (_: SecurityException) {
                false
            } catch (_: IllegalArgumentException) {
                // E.g. an instance name that the system does not accept.
                false
            }

            override fun unbind(connection: ServiceConnection) {
                try {
                    context.unbindService(connection)
                } catch (_: IllegalArgumentException) {
                    // Not bound anymore.
                }
            }
        }
    }
}
