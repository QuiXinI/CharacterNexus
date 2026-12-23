package ru.quasaris.characternexus.util

/**
 * Whether this platform supports registering file associations
 * ("Open with" entries in the system file manager).
 */
expect fun supportsFileAssociations(): Boolean

expect fun areFileAssociationsEnabled(): Boolean

expect fun setFileAssociationsEnabled(enabled: Boolean)
