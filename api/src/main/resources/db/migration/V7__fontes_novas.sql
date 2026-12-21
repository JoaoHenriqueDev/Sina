-- MANUAL: a pessoa protegida avisou que fez um Pix e acha que foi golpe (botão "caí no golpe").
-- SHARED: mensagem que a pessoa compartilhou ou colou no app para conferir.
ALTER TABLE alert DROP CONSTRAINT ck_alert_source;
ALTER TABLE alert ADD CONSTRAINT ck_alert_source CHECK (source IN ('SMS', 'WHATSAPP', 'MANUAL', 'SHARED'));
