package br.ia.sina.api.analysis.model;

public enum Source {
    SMS,
    WHATSAPP,
    /** Aviso da própria pessoa ("fiz um Pix e acho que foi golpe"); só entra por POST /v1/alerts/manual. */
    MANUAL,
    /** Mensagem compartilhada com o app ou colada nele para conferir. */
    SHARED
}
