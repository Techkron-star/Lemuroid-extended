package com.swordfish.lemuroid.app.shared.coreoptions

import com.swordfish.lemuroid.lib.core.CoreVariable
import com.swordfish.libretrodroid.Variable
import java.io.Serializable

data class CoreOption(
    val variable: CoreVariable,
    val name: String,
    val optionValues: List<String>,
) : Serializable {
    companion object {
        fun fromLibretroDroidVariable(variable: Variable): CoreOption {
            val key = requireNotNull(variable.key)
            val description = variable.description.orEmpty()
            val name = description.substringBefore(';').trim().ifEmpty { key }
            val values =
                description.substringAfter(';', "")
                    .split('|')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
            val coreVariable = CoreVariable(key, variable.value.orEmpty())
            return CoreOption(coreVariable, name, values)
        }
    }
}
