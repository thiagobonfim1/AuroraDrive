package app.aurora.drive.service

import android.service.notification.NotificationListenerService

/**
 * Serviço vazio de propósito: o Android só permite ler as sessões de mídia ativas
 * de apps que têm um NotificationListenerService habilitado pelo usuário.
 */
class MediaNotificationListener : NotificationListenerService()
