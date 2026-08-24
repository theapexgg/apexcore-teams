#!/usr/bin/env node
/**
 * Generates src/main/resources/battlepass_rewards.yml.
 * Run from repo root: node scripts/generate_battlepass_yaml.mjs
 * Or from this folder: node generate_battlepass_yaml.mjs
 * Logic lives in battlepass_reward_logic.mjs (keep in sync with BattlePassRewardTable.java).
 */

import { writeFileSync } from "fs";
import { dirname, join } from "path";
import { fileURLToPath } from "url";
import {
  MAX_LEVEL,
  freeReward,
  premiumReward,
} from "./battlepass_reward_logic.mjs";

const __dirname = dirname(fileURLToPath(import.meta.url));
const OUT = join(__dirname, "..", "src", "main", "resources", "battlepass_rewards.yml");

function yamlQuote(s) {
  return `"${s.replace(/\\/g, "\\\\").replace(/"/g, '\\"')}"`;
}

function renderLevel(level) {
  const lines = [`  ${level}:`];
  for (const track of ["free", "premium"]) {
    const reward = track === "free" ? freeReward(level) : premiumReward(level);
    lines.push(`    ${track}:`);
    lines.push(`      name: ${yamlQuote(reward.name)}`);
    lines.push(`      icon: ${reward.icon}`);
    lines.push("      commands:");
    for (const cmd of reward.commands) {
      lines.push(`        - ${yamlQuote(cmd)}`);
    }
  }
  return lines.join("\n");
}

const header = `# ==========================================
# THE APEX - BATTLE PASS REWARDS (${MAX_LEVEL} Tiers)
# ==========================================
# S3: scarce free track; premium = Spring-tier paid pass feel.
# P4U3 set pieces (setp4u3_*), weekly vouchers only, L1 pets sparse, APEX key at 100/200.
# Loaded from plugins/ApexCore/battlepass_rewards.yml on the server.
# Regenerate: node scripts/generate_battlepass_yaml.mjs
# Reload in-game: /pass reload
# Edit live: /pass editor (apex.admin)
# Use %player% in commands.

levels:
`;

const body = [];
for (let level = 1; level <= MAX_LEVEL; level++) {
  body.push(renderLevel(level));
}

writeFileSync(OUT, header + body.join("\n") + "\n", "utf8");

let freeEco = 0;
let premEco = 0;
let setPieces = 0;
let monthly = 0;
let p5sets = 0;
let pets = 0;
let weekly = 0;
for (let level = 1; level <= MAX_LEVEL; level++) {
  for (const cmd of freeReward(level).commands) {
    const m = cmd.match(/^eco give %player% (\d+)$/);
    if (m) freeEco += parseInt(m[1], 10);
  }
  for (const cmd of premiumReward(level).commands) {
    const m = cmd.match(/^eco give %player% (\d+)$/);
    if (m) premEco += parseInt(m[1], 10);
    if (cmd.includes("setp4u3_") && cmd.includes("_random")) setPieces++;
    if (cmd.includes("set_") && !cmd.includes("setp4u3_") && cmd.includes("_random")) p5sets++;
    if (cmd.includes("_monthly")) monthly++;
    if (cmd.includes("_weekly") || cmd.includes("voucher_special")) weekly++;
    if (cmd.startsWith("pet give")) pets++;
  }
}

console.log(`Wrote ${OUT}`);
console.log(`Tiers: 1-${MAX_LEVEL}`);
console.log(`Total eco (free): $${freeEco.toLocaleString()}`);
console.log(`Total eco (premium): $${premEco.toLocaleString()}`);
console.log(`Premium setp4u3 pieces: ${setPieces}`);
console.log(`Legacy set_* (bad): ${p5sets}`);
console.log(`Monthly vouchers (bad): ${monthly}`);
console.log(`Weekly/special vouchers: ${weekly}`);
console.log(`Pets: ${pets}`);
