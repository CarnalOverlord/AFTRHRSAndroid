package za.co.aftrhrs.data

/** Marks a best-effort result as intentionally ignored after its side effects. */
internal fun Result<*>.discard() = Unit
