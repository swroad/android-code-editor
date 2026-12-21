/**
 * Minimal stand-ins for desktop Java classes that Android does not have, used by the on-device
 * Kotlin compiler. The build rewrites the compiler's references (java.lang.management, java.awt,
 * javax.swing, java.beans.Introspector, javax.management) to these classes; see
 * relocateKotlinCompiler in app/build.gradle.kts. Only what the compiler calls is here.
 */
package app.pocketcode.kshim;
