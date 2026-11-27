// index.html에서 불러오는 스크립트예요. ▶ 미리보기에서 동작해요.
const button = document.getElementById("counter");
const count = document.getElementById("count");
let clicks = 0;

button.addEventListener("click", () => {
  clicks++;
  count.textContent = clicks;
});
