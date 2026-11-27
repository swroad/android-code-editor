/* Pocket Code 예제: C (TinyCC로 컴파일해서 바로 실행) */
#include <stdio.h>

int main(void) {
    int a, b;
    printf("두 정수를 입력하세요: ");
    if (scanf("%d %d", &a, &b) != 2) {
        printf("정수 두 개를 입력해 주세요.\n");
        return 1;
    }
    printf("%d + %d = %d\n", a, b, a + b);

    for (int i = 1; i <= 5; i++) {
        printf("%d의 제곱은 %d\n", i, i * i);
    }
    return 0;
}
