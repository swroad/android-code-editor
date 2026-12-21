// Kotlin 예제: 입력 받기, 데이터 클래스, 리스트와 람다

data class Student(val name: String, val score: Int)

fun main() {
    print("이름을 입력하세요: ")
    val name = readln().trim()
    println("안녕하세요, ${name}님!")

    val students = listOf(Student("Kim", 90), Student("Lee", 72), Student("Park", 85))
    val average = students.map { it.score }.average()
    println("평균 점수: %.1f".format(average))
    println("평균 이상: " + students.filter { it.score >= average }.joinToString { it.name })

    val grades = students.groupBy { if (it.score >= 80) "A" else "B" }
    for ((grade, list) in grades.toSortedMap()) {
        println("$grade: ${list.map { it.name }}")
    }
}
