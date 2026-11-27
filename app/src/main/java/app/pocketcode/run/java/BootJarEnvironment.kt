package app.pocketcode.run.java

import org.eclipse.jdt.internal.compiler.classfmt.ClassFileReader
import org.eclipse.jdt.internal.compiler.env.INameEnvironment
import org.eclipse.jdt.internal.compiler.env.NameEnvironmentAnswer
import java.io.File
import java.util.zip.ZipFile

/**
 * Tells ECJ where library classes are: the java.* class stubs in [jar].
 *
 * ECJ's own batch FileSystem cannot be used on Android because its static initializer needs
 * javax.lang.model, which Android does not have.
 *
 * @param sourcePackages packages declared by the sources being compiled ("com/example"), so that
 *                       qualified names into them resolve.
 */
class BootJarEnvironment(jar: File, sourcePackages: Collection<String>) : INameEnvironment {
    private val zip = ZipFile(jar)
    private val packages = HashSet<String>()

    init {
        for (entry in zip.entries()) {
            if (entry.isDirectory || !entry.name.endsWith(".class")) continue
            addWithParents(entry.name.substringBeforeLast('/', ""))
        }
        sourcePackages.forEach { addWithParents(it) }
    }

    private fun addWithParents(pkg: String) {
        var p = pkg
        while (p.isNotEmpty() && packages.add(p)) {
            p = p.substringBeforeLast('/', "")
        }
    }

    override fun findType(compoundTypeName: Array<CharArray>): NameEnvironmentAnswer? =
        find(compoundTypeName.joinToString("/") { String(it) })

    override fun findType(typeName: CharArray, packageName: Array<CharArray>?): NameEnvironmentAnswer? {
        val pkg = packageName?.joinToString("/") { String(it) }.orEmpty()
        return find(if (pkg.isEmpty()) String(typeName) else "$pkg/${String(typeName)}")
    }

    private fun find(binaryName: String): NameEnvironmentAnswer? {
        val path = "$binaryName.class"
        val entry = zip.getEntry(path) ?: return null
        return try {
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            NameEnvironmentAnswer(ClassFileReader(bytes, path.toCharArray()), null)
        } catch (e: Exception) {
            null
        }
    }

    override fun isPackage(parentPackageName: Array<CharArray>?, packageName: CharArray): Boolean {
        val parent = parentPackageName?.joinToString("/") { String(it) }.orEmpty()
        val name = if (parent.isEmpty()) String(packageName) else "$parent/${String(packageName)}"
        return name in packages
    }

    override fun cleanup() {}

    fun close() = zip.close()
}
