package com.robincartal.mycalendar.data.model

import java.time.LocalDate
import java.time.LocalTime

/** Un agenda du téléphone (Google ou autre, déjà synchronisé par Android). */
data class CalendarInfo(
    val id: Long,
    val name: String,
    val account: String,
    /** Couleur ARGB de l'agenda */
    val color: Int,
    val visible: Boolean,
)

/**
 * Une occurrence d'événement (les événements récurrents donnent une occurrence par date), en dates locales.
 * Un événement « toute la journée » du 3 au 5 a startDate = 3 et endDate = 5 (dernier jour compris).
 */
data class EventInstance(
    val eventId: Long,
    val title: String,
    val calendarId: Long,
    /** Couleur ARGB réelle : celle de l'événement s'il en a une, sinon celle de son agenda */
    val color: Int,
    val allDay: Boolean,
    val startDate: LocalDate,
    /** Dernier jour où l'événement apparaît (compris) */
    val endDate: LocalDate,
    /** Heure de début (événements horaires seulement) */
    val startTime: LocalTime?,
    val beginMillis: Long,
    val endMillis: Long,
) {
    /** Sur plusieurs jours (ou toute la journée) : affiché en bandeau. */
    val isBanner: Boolean get() = allDay || endDate.isAfter(startDate)
}
