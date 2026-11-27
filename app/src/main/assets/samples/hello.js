// Pocket Code 예제: JavaScript (QuickJS로 실행)
// prompt()로 터미널에서 입력을 받을 수 있어요.

const name = prompt("이름을 입력하세요: ");
console.log(`안녕하세요, ${name}님!`);

const fruits = ["사과", "바나나", "딸기"];
fruits.forEach((fruit, i) => console.log(`${i + 1}. ${fruit}`));

const total = [1, 2, 3, 4, 5].reduce((a, b) => a + b, 0);
console.log("1부터 5까지의 합:", total);
