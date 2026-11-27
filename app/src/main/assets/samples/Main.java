// Pocket Code 예제: Java (기기에서 ECJ로 컴파일하고 D8로 변환해서 실행)
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    record Student(String name, int score) {}

    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        System.out.print("학생 수를 입력하세요: ");
        int n = sc.nextInt();

        List<Student> students = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            System.out.print(i + "번째 이름과 점수: ");
            students.add(new Student(sc.next(), sc.nextInt()));
        }

        double average = students.stream().mapToInt(Student::score).average().orElse(0);
        System.out.printf("평균 점수: %.1f%n", average);
        students.stream()
                .filter(s -> s.score() >= average)
                .forEach(s -> System.out.println("평균 이상: " + s.name()));
    }
}
