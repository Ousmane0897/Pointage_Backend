package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Dto.stockv2.NotificationStockDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;


/**
 * Publication des notifications de validation stock (7.4) :
 * - broadcast sur {@code /topic/stock-validations} (toute soumission + décision) ;
 * - le ciblage {@code /user/queue/notifications-stock} est retiré en 1k (D14) : notifications persistées
 *   ({@code NotificationsBonsPersistees}, {@code /user/queue/notifications}).
 * Toute défaillance WebSocket est loggée sans casser la transaction métier.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockNotificationService {

    private static final String TOPIC = "/topic/stock-validations";

    private final SimpMessagingTemplate messagingTemplate;

    public void diffuser(NotificationStockDto dto) {
        try {
            messagingTemplate.convertAndSend(TOPIC, dto);
        } catch (Exception e) {
            log.warn("Diffusion stock-validations échouée : {}", e.getMessage());
        }
    }
}
