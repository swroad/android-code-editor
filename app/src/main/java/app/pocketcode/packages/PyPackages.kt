package app.pocketcode.packages

import android.content.Context
import app.pocketcode.run.Runtimes
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A package installed with pip in the user site-packages. */
data class InstalledPackage(
    val name: String,
    val version: String,
    val summary: String,
    /** False for packages pip pulled in as dependencies of others. */
    val requested: Boolean,
)

/** What PyPI says about a package (https://pypi.org/pypi/NAME/json). */
data class PyPiInfo(
    val name: String,
    val version: String,
    val summary: String,
    val homePage: String?,
    /** A wheel that works everywhere exists ("py3-none-any"), so no C code needs compiling. */
    val pureWheel: Boolean,
)

/** A package suggested in the package view. */
data class Suggestion(val name: String, val description: String, val needsAndroidBuild: Boolean = false)

/** Python packages: what is installed, PyPI lookups and the suggestions. Call off the main thread. */
object PyPackages {
    /** PEP 503 normalized name: "Beautiful_Soup4" and "beautifulsoup4" are the same package. */
    fun normalize(name: String): String = name.trim().lowercase().replace(Regex("[-_.]+"), "-")

    fun installed(context: Context): List<InstalledPackage> {
        val site = Runtimes.userSitePackages(context)
        val dirs = site.listFiles { f -> f.isDirectory && f.name.endsWith(".dist-info") } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val meta = File(dir, "METADATA").takeIf { it.exists() } ?: return@mapNotNull null
            val headers = readHeaders(meta)
            val name = headers["Name"] ?: dir.name.substringBefore('-')
            InstalledPackage(
                name = name,
                version = headers["Version"] ?: dir.name.removeSuffix(".dist-info").substringAfter('-', ""),
                summary = headers["Summary"].orEmpty(),
                requested = File(dir, "REQUESTED").exists(),
            )
        }.sortedWith(compareBy({ !it.requested }, { it.name.lowercase() }))
    }

    /** The email-style header block at the top of a METADATA file. */
    private fun readHeaders(file: File): Map<String, String> {
        val headers = HashMap<String, String>()
        file.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0 && !line[0].isWhitespace()) headers.putIfAbsent(line.substring(0, colon), line.substring(colon + 1).trim())
            }
        }
        return headers
    }

    /** Looks a package up by name on PyPI; null if there is no such package. */
    fun lookup(name: String): PyPiInfo? {
        val n = normalize(name)
        if (n.isEmpty()) return null
        val url = URL("https://pypi.org/pypi/${URLEncoder.encode(n, "UTF-8")}/json")
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/json")
        return try {
            if (conn.responseCode == 404) return null
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            parse(json)
        } catch (e: FileNotFoundException) {
            null
        } finally {
            conn.disconnect()
        }
    }

    internal fun parse(json: JSONObject): PyPiInfo {
        val info = json.getJSONObject("info")
        val urls = json.optJSONArray("urls")
        var pure = false
        if (urls != null) {
            for (i in 0 until urls.length()) {
                val file = urls.getJSONObject(i).optString("filename")
                if (file.endsWith("-none-any.whl")) pure = true
            }
        }
        val project = info.optJSONObject("project_urls")
        val home = info.optString("home_page").takeIf { it.isNotBlank() && it != "null" }
            ?: project?.optString("Homepage")?.takeIf { it.isNotBlank() }
            ?: project?.optString("Source")?.takeIf { it.isNotBlank() }
        return PyPiInfo(
            name = info.getString("name"),
            version = info.optString("version"),
            summary = info.optString("summary").takeIf { it != "null" }.orEmpty(),
            homePage = home,
            pureWheel = pure,
        )
    }

    /** Pure Python packages that install anywhere, useful for learning and small programs. */
    val suggestions = listOf(
        Suggestion("requests", "웹 요청을 쉽게 보내요 (웹 API, 파일 다운로드)"),
        Suggestion("beautifulsoup4", "HTML 문서를 읽고 원하는 부분을 뽑아요 (웹 스크래핑)"),
        Suggestion("rich", "터미널에 색, 표, 진행 막대, 마크다운을 예쁘게 출력해요"),
        Suggestion("colorama", "터미널 글자에 색을 입혀요"),
        Suggestion("tqdm", "반복문에 진행 막대를 붙여요"),
        Suggestion("tabulate", "리스트를 깔끔한 표로 출력해요"),
        Suggestion("python-dateutil", "날짜와 시간 계산, 다양한 날짜 형식 읽기"),
        Suggestion("sympy", "기호 수학: 방정식 풀이, 미분, 적분, 인수분해"),
        Suggestion("networkx", "그래프(노드와 간선) 자료구조와 알고리즘"),
        Suggestion("pygments", "코드에 문법 색칠을 해서 출력해요"),
        Suggestion("emoji", ":thumbs_up: 같은 이름을 이모지로 바꿔요"),
        Suggestion("faker", "이름, 주소 같은 가짜 테스트 데이터를 만들어요"),
        Suggestion("art", "글자를 큰 아스키 아트로 바꿔요"),
    )

    /**
     * Packages with C code: they need Android builds from the extra index (Chaquopy). Installing
     * numpy from it works; importing it does not work on this runtime yet (experimental).
     */
    val androidBuildSuggestions = listOf(
        Suggestion("numpy", "배열과 수치 계산 (행렬, 통계)", needsAndroidBuild = true),
        Suggestion("pandas", "표 형태 데이터 분석 (CSV 읽기, 집계)", needsAndroidBuild = true),
        Suggestion("matplotlib", "그래프 그리기 (이미지 파일로 저장)", needsAndroidBuild = true),
        Suggestion("pillow", "이미지 열기, 자르기, 크기 바꾸기", needsAndroidBuild = true),
    )
}
