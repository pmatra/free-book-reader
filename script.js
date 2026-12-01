"use strict";

const canvas = document.querySelector("canvas");
const ctx = canvas.getContext("2d");
const sample = document.querySelector(".sample");
const status = document.querySelector(".sample-status");
const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");
let speaking = false;
let speech;

function draw(time = 0) {
  if (!ctx) return;
  ctx.clearRect(0, 0, 640, 480);
  const glow = ctx.createRadialGradient(320, 245, 10, 320, 245, 285);
  glow.addColorStop(0, "#713f55");
  glow.addColorStop(.58, "#472739");
  glow.addColorStop(1, "#1d161c00");
  ctx.fillStyle = glow;
  ctx.fillRect(0, 0, 640, 480);

  for (let i = 0; i < 64; i++) {
    const x = 62 + (i * 139.57) % 520;
    const y = 35 + (i * 71.37) % 310;
    ctx.fillStyle = i % 5 === 0 ? "#ffbd8f8c" : "#f9aeae36";
    ctx.beginPath();
    ctx.arc(x, y, i % 5 === 0 ? 1.65 : .8, 0, Math.PI * 2);
    ctx.fill();
  }

  const wave = ctx.createLinearGradient(30, 0, 610, 0);
  wave.addColorStop(0, "#e377ac00");
  wave.addColorStop(.22, "#e984bd");
  wave.addColorStop(.5, "#ffe5a7");
  wave.addColorStop(.78, "#f185ad");
  wave.addColorStop(1, "#f185ad00");
  ctx.strokeStyle = wave;
  ctx.shadowColor = "#ff8cad";
  ctx.shadowBlur = 12;
  for (let strand = 0; strand < 9; strand++) {
    ctx.lineWidth = strand === 4 ? 2 : 1.05;
    ctx.globalAlpha = 1 - Math.abs(strand - 4) * .12;
    ctx.beginPath();
    for (let x = 28; x <= 612; x += 2) {
      const t = (x - 320) / 292;
      const envelope = Math.exp(-6 * t * t);
      const phase = time / 650;
      const y = 240 - 49 * (1 - t * t)
        + envelope * (50 + strand * 2.8) * Math.sin(11.4 * t + strand * .31 + phase)
        + 20 * Math.sin(4.5 * t - strand * .21)
        + (strand - 4) * 8 * Math.abs(t);
      if (x === 28) ctx.moveTo(x, y);
      else ctx.lineTo(x, y);
    }
    ctx.stroke();
  }
  ctx.globalAlpha = 1;
  ctx.shadowBlur = 0;

  const seamGlow = ctx.createRadialGradient(320, 313, 2, 320, 313, 120);
  seamGlow.addColorStop(0, "#ffbe7877");
  seamGlow.addColorStop(1, "#ffbe7800");
  ctx.fillStyle = seamGlow;
  ctx.fillRect(195, 193, 250, 213);

  ctx.fillStyle = "#170e19a0";
  ctx.beginPath();
  ctx.ellipse(320, 389, 228, 22, 0, 0, Math.PI * 2);
  ctx.fill();

  function page(side, drop) {
    ctx.beginPath();
    ctx.moveTo(320, 319 + drop);
    ctx.bezierCurveTo(320 + side * 53, 271 + drop, 320 + side * 111, 295 + drop, 320 + side * 148, 287 + drop);
    ctx.lineTo(320 + side * 211, 355 + drop);
    ctx.bezierCurveTo(320 + side * 140, 349 + drop, 320 + side * 52, 359 + drop, 320, 383 + drop);
    ctx.closePath();
  }

  for (const side of [-1, 1]) {
    for (const [drop, color] of [[11, "#b26361"], [7, "#a56d62"], [3, "#d6a482"]]) {
      page(side, drop);
      ctx.fillStyle = color;
      ctx.fill();
      ctx.strokeStyle = "#49282f";
      ctx.lineWidth = 1.2;
      ctx.stroke();
    }
    page(side, 0);
    const paper = ctx.createLinearGradient(320, 350, 320 + side * 185, 294);
    paper.addColorStop(0, "#b77067");
    paper.addColorStop(.29, "#f9cb9a");
    paper.addColorStop(1, side === 1 ? "#ebaf8d" : "#ffe2af");
    ctx.fillStyle = paper;
    ctx.fill();
    ctx.strokeStyle = "#ffe5b5";
    ctx.lineWidth = 1.1;
    ctx.stroke();

    ctx.strokeStyle = "#75494c70";
    for (let line = 0; line < 7; line++) {
      const shift = line * 6;
      ctx.beginPath();
      ctx.moveTo(320 + side * 19, 323 + shift);
      ctx.bezierCurveTo(320 + side * 55, 303 + shift, 320 + side * 103, 300 + shift, 320 + side * (137 + line * 5), 301 + shift);
      ctx.stroke();
    }
  }
  ctx.strokeStyle = "#ffcf9d";
  ctx.beginPath();
  ctx.moveTo(320, 319);
  ctx.lineTo(320, 383);
  ctx.stroke();
}

function animate(time) {
  if (!speaking || reducedMotion.matches) return;
  draw(time);
  requestAnimationFrame(animate);
}

function resetSample(message = "") {
  speaking = false;
  speech = undefined;
  sample.innerHTML = '<span aria-hidden="true">▶</span> Play a sample';
  status.textContent = message;
  draw();
}

draw();

if ("speechSynthesis" in window && "SpeechSynthesisUtterance" in window) {
  sample.hidden = false;
  sample.addEventListener("click", () => {
    if (speaking) {
      resetSample();
      speechSynthesis.cancel();
      return;
    }

    const utterance = new SpeechSynthesisUtterance(
      "The last light slipped between the shelves. She opened the book, and the room filled with the sound of rain."
    );
    speech = utterance;
    utterance.lang = "en";
    utterance.rate = .9;
    utterance.onend = () => {
      if (speech === utterance) resetSample();
    };
    utterance.onerror = () => {
      if (speech === utterance) resetSample("Audio is unavailable in this browser.");
    };
    speaking = true;
    sample.innerHTML = '<span aria-hidden="true">■</span> Stop sample';
    status.textContent = "Using your browser’s voice.";
    speechSynthesis.speak(utterance);
    requestAnimationFrame(animate);
  });
}

