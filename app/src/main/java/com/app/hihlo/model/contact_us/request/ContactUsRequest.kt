package com.app.hihlo.model.contact_us.request

/**
 * POST contact-us. The backend reads message, phone and imageUrl (one screenshot). The new
 * Contact Us page (Ajay 2026-12-17) also sends category, email, imageUrls (up to 3), username
 * and appVersion; until the backend stores those fields, the same details are also written
 * into [message] so support still sees them.
 */
data class ContactUsRequest(
    val message: String? = null,
    val phone: String? = null,
    val imageUrl: String? = null,
    val category: String? = null,
    val email: String? = null,
    val imageUrls: List<String>? = null,
    val username: String? = null,
    val appVersion: String? = null,
    /** Report a Problem page (Ajay 2026-12-17): not stored by the backend yet, also in [message]. */
    val problemType: String? = null,
    val place: String? = null,
    val videoUrl: String? = null,
    val deviceInfo: String? = null,
)
