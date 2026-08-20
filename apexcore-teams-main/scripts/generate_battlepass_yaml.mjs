#!/usr/bin/env node
/**
 * Generates src/main/resources/battlepass_rewards.yml.
 * Run: node scripts/generate_battlepass_yaml.mjs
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
# Scarce-loot tuned: low eco, consumables/keys on filler tiers, rare gear at sparse milestones.
# Loaded from plugins/ApexCore/battlepass_rewards.yml on the server.
# Regenerate: node scripts/generate_battlepass_yaml.mjs
# Reload in-game: /pass reload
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
let p4u3 = 0;
for (let level = 1; level <= MAX_LEVEL; level++) {
  for (const cmd of freeReward(level).commands) {
    const m = cmd.match(/^eco give %player% (\d+)$/);
    if (m) freeEco += parseInt(m[1], 10);
  }
  for (const cmd of premiumReward(level).commands) {
    const m = cmd.match(/^eco give %player% (\d+)$/);
    if (m) premEco += parseInt(m[1], 10);
    if (cmd.includes("set_") && cmd.includes("_random")) setPieces++;
    if (cmd.includes("p4u3") || cmd.includes("p5u5") || cmd.includes("damagesword")) p4u3++;
  }
}

console.log(`Wrote ${OUT}`);
console.log(`Tiers: 1-${MAX_LEVEL}`);
console.log(`Total eco (free): $${freeEco.toLocaleString()}`);
console.log(`Total eco (premium): $${premEco.toLocaleString()}`);
console.log(`Premium set_random pieces: ${setPieces}`);
console.log(`Premium p4u3/p5u5/damagesword: ${p4u3}`);
