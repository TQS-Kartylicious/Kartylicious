package pt.ua.kartylicious.payments.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataWebhookEventRepository extends JpaRepository<WebhookEventEntity, String> {}
