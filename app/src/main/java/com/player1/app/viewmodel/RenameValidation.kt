package com.player1.app.viewmodel

/** Outcome of checking a typed name before a rename. */
sealed interface RenameCheck {
    /** Nothing to do (same name, or only the letter case differs). */
    data object Unchanged : RenameCheck

    /** [baseName] is the name without extension, [fileName] the full new file name. */
    data class Valid(val baseName: String, val fileName: String) : RenameCheck

    data class Invalid(val reason: String) : RenameCheck
}

private const val MAX_FILE_NAME_BYTES = 255
private val RESERVED_CHARS = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')

/**
 * Validates [input] as the new name of a file called [currentBaseName].[extension]. The extension is kept: a typed
 * trailing ".[extension]" is ignored. [siblingFileNames] are the file names in the same folder (the file itself may be
 * included); a new name equal to one of them, ignoring case, is a conflict.
 */
fun checkRename(
    input: String,
    currentBaseName: String,
    extension: String,
    siblingFileNames: Collection<String>
): RenameCheck {
    var name = input.trim()
    val suffix = if (extension.isEmpty()) "" else ".$extension"
    if (suffix.isNotEmpty() && name.length > suffix.length && name.endsWith(suffix, ignoreCase = true)) {
        name = name.dropLast(suffix.length).trim()
    }
    if (name.isEmpty()) return RenameCheck.Invalid("Name cannot be empty")
    if (name.any { it in RESERVED_CHARS || it.code < 0x20 || it.code == 0x7f }) {
        return RenameCheck.Invalid("Name cannot contain / \\ : * ? \" < > |")
    }
    if (name.startsWith(".")) return RenameCheck.Invalid("Name cannot start with a dot")
    val fileName = name + suffix
    if (fileName.toByteArray(Charsets.UTF_8).size > MAX_FILE_NAME_BYTES) return RenameCheck.Invalid("Name is too long")
    if (name.equals(currentBaseName, ignoreCase = true)) return RenameCheck.Unchanged
    // The file's own name is the "unchanged" case above, so any match here is another file
    if (siblingFileNames.any { it.equals(fileName, ignoreCase = true) }) return RenameCheck.Invalid("A file with that name already exists")
    return RenameCheck.Valid(name, fileName)
}
