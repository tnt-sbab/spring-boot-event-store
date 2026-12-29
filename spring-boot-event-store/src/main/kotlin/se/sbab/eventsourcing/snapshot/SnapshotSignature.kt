/**
 * Copyright 2024 SBAB Bank AB
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package se.sbab.eventsourcing.snapshot

import java.lang.reflect.GenericArrayType
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import java.security.MessageDigest

/**
 * Computes a hash of the structure of a class: the names and generic types of all instance fields, recursively for
 * application types, plus the [Snapshottable.version]. It plays the same role as a serialVersionUID but is derived
 * automatically, so a changed aggregate class never matches a snapshot written by an older version of the code.
 * The signature of a class cannot change at runtime, so it is computed once per class.
 */
object SnapshotSignature {
    private val signatures = object : ClassValue<String>() {
        override fun computeValue(type: Class<*>) = compute(type)
    }

    fun of(type: Class<*>): String = signatures.get(type)

    private fun compute(type: Class<*>): String {
        val description = StringBuilder()
        describe(type, description, mutableSetOf())
        description.append("version=").append(type.getAnnotation(Snapshottable::class.java)?.version ?: 0)
        return MessageDigest.getInstance("SHA-256")
            .digest(description.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private fun describe(type: Class<*>, description: StringBuilder, visited: MutableSet<Class<*>>) {
        if (!isApplicationType(type) || !visited.add(type)) return
        description.append(type.name).append('{')
        if (type.isEnum) {
            type.enumConstants.joinTo(description, ",") { (it as Enum<*>).name }
        } else {
            instanceFields(type).sortedBy { it.name }.forEach { field ->
                description.append(field.name).append(':').append(field.genericType.typeName).append(';')
                referencedClasses(field.genericType).forEach { describe(it, description, visited) }
            }
        }
        description.append('}')
    }

    private fun instanceFields(type: Class<*>) = generateSequence(type) { it.superclass }
        .filter { isApplicationType(it) }
        .flatMap { it.declaredFields.asSequence() }
        .filter { !Modifier.isStatic(it.modifiers) && !Modifier.isTransient(it.modifiers) && !it.isSynthetic }
        .toList()

    private fun referencedClasses(type: Type): List<Class<*>> = when (type) {
        is Class<*> -> if (type.isArray) referencedClasses(type.componentType) else listOf(type)
        is ParameterizedType -> referencedClasses(type.rawType) + type.actualTypeArguments.flatMap(::referencedClasses)
        is GenericArrayType -> referencedClasses(type.genericComponentType)
        is WildcardType -> (type.upperBounds + type.lowerBounds).flatMap(::referencedClasses)
        else -> emptyList()
    }

    private fun isApplicationType(type: Class<*>) =
        !type.isPrimitive && !type.isArray && !type.name.startsWith("java.") && !type.name.startsWith("kotlin.")
}
