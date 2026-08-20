/**
 * Shared battle pass reward logic (scarce loot / low eco).
 * Keep in sync with BattlePassRewardTable.java
 */

export const MAX_LEVEL = 200;

function decadeCycle(level) {
  const c = level % 100;
  return c === 0 ? 100 : c;
}

function freeDecadeKey(level) {
  switch (decadeCycle(level)) {
    case 10:
    case 30:
      return "vote";
    case 20:
    case 70:
      return "kill";
    case 40:
    case 80:
      return "parkour";
    case 50:
    case 90:
      return "event";
    case 60:
      return "koth";
    default:
      return "vote";
  }
}

function bundle(name, icon, commands) {
  return { name, icon, commands: commands.filter(Boolean) };
}

function smallFreeEco(level) {
  return Math.min(400, 120 + level * 3);
}

function tinyFreeEco(level) {
  return Math.min(280, 80 + level * 2);
}

function smallPremEco(level) {
  return Math.min(450, 150 + level * 2);
}

export function freeReward(level) {
  if (level === MAX_LEVEL) {
    return bundle(
      "&6&lUltimate Season Capstone",
      "EMERALD_BLOCK",
      [
        "crate key %player% event 1",
        "crate key %player% spring 1",
        "crate key %player% parkour 1",
        "eco give %player% 3500",
      ]
    );
  }
  if (level === 100) {
    return bundle("&6&lSeason Capstone", "EMERALD", [
      "crate key %player% event 1",
      "crate key %player% spring 1",
      "eco give %player% 2000",
    ]);
  }
  if (level % 50 === 0) {
    return bundle("&e&lTier " + level + " Bounty", "TRIPWIRE_HOOK", [
      "crate key %player% spring 1",
      "giveitem xpbottle_5k %player%",
      "eco give %player% " + (level === 50 ? 1200 : 1500),
    ]);
  }
  if (level % 25 === 0) {
    return bundle("&e&lTier " + level + " Cache", "TRIPWIRE_HOOK", [
      "crate key %player% vote 1",
      "crate key %player% kill 1",
      "eco give %player% " + (1000 + level * 2),
    ]);
  }
  if (level % 10 === 0) {
    return bundle("&e&lTier " + level + " Milestone", "TRIPWIRE_HOOK", [
      "crate key %player% " + freeDecadeKey(level) + " 1",
      "eco give %player% " + Math.min(500, 300 + level),
    ]);
  }
  if (level % 5 === 0) {
    const item =
      (level / 5) % 2 === 0
        ? "giveitem xpbottle_5k %player%"
        : "giveitem combatweb %player%";
    return bundle(
      (level / 5) % 2 === 0 ? "&7&lXP Booster" : "&7&lCombat Utility Bundle",
      (level / 5) % 2 === 0 ? "EXP_BOTTLE" : "WEB",
      [item, "eco give %player% " + Math.min(250, 150 + level)]
    );
  }

  const mod = level % 4;
  if (mod === 1) {
    return bundle("&7&lSupply Drop", "GOLD_NUGGET", [
      "eco give %player% " + smallFreeEco(level),
    ]);
  }
  if (mod === 2) {
    const items = [
      "giveitem xpbottle_5k %player%",
      "giveitem combatweb %player%",
      "giveitem book_common %player%",
    ];
    const names = ["&7&lXP Tonic", "&7&lCombat Web", "&7&lCommon Enchant"];
    const icons = ["EXP_BOTTLE", "WEB", "BOOK"];
    const idx = Math.floor(level / 4) % 3;
    return bundle(names[idx], icons[idx], [items[idx]]);
  }
  if (mod === 3) {
    return bundle("&7&lMobCoin Stipend", "INK_SACK", [
      "mobcoins give %player% " + (10 + Math.floor(level / 10)),
    ]);
  }
  return bundle("&7&lPatrol Payout", "INK_SACK", [
    "eco give %player% " + tinyFreeEco(level),
  ]);
}

function premiumDecadeExtras(level) {
  const cycle = decadeCycle(level);
  const secondHalf = level > 100;

  if (!secondHalf) {
    switch (cycle) {
      case 10:
        return {
          name: "&6&lPremium Utility Pack",
          icon: "PAPER",
          cmds: [
            "giveitem rename %player%",
            "giveitem stattrak %player%",
            "mobcoins give %player% 40",
          ],
        };
      case 20:
        return {
          name: "&6&lPremium Key Bundle",
          icon: "TRIPWIRE_HOOK",
          cmds: [
            "crate key %player% spring 1",
            "crate key %player% event 1",
          ],
        };
      case 30:
        return {
          name: "&6&lRare Enchant Tome",
          icon: "BOOK",
          cmds: ["giveitem book_rare %player%", "mobcoins give %player% 35"],
        };
      case 40:
        return {
          name: "&6&lStimulant Pack",
          icon: "POTION",
          cmds: [
            "giveitem pot_strength2_burst %player%",
            "giveitem pot_hyper %player%",
          ],
        };
      case 50:
        return {
          name: "&6&lVault Unlocker",
          icon: "PAPER",
          cmds: [
            "giveitem vault_unlocker %player%",
            "mobcoins give %player% 50",
          ],
        };
      case 60:
        return {
          name: "&6&lKOTH Key Cache",
          icon: "TRIPWIRE_HOOK",
          cmds: ["crate key %player% koth 1", "mobcoins give %player% 45"],
        };
      case 70:
        return {
          name: "&6&lImmortal Set Piece",
          icon: "DIAMOND_CHESTPLATE",
          cmds: ["giveitem set_immortal_random %player%"],
        };
      case 80:
        return {
          name: "&6&lSpecial Kit Voucher",
          icon: "PAPER",
          cmds: ["giveitem voucher_special_kit %player%"],
        };
      case 90:
        return {
          name: "&6&lEvent Booster",
          icon: "TRIPWIRE_HOOK",
          cmds: [
            "crate key %player% event 1",
            "mobcoins give %player% 75",
          ],
        };
      default:
        return null;
    }
  }

  switch (cycle) {
    case 10:
      return {
        name: "&6&lEnchant Resupply",
        icon: "BOOK",
        cmds: ["giveitem book_rare %player%", "mobcoins give %player% 45"],
      };
    case 20:
      return {
        name: "&6&lVote & Kill Bundle",
        icon: "TRIPWIRE_HOOK",
        cmds: [
          "crate key %player% vote 1",
          "crate key %player% kill 1",
        ],
      };
    case 30:
      return {
        name: "&6&lLegendary Tome",
        icon: "BOOK",
        cmds: ["giveitem book_legendary %player%"],
      };
    case 40:
      return {
        name: "&6&lRage Serum",
        icon: "POTION",
        cmds: ["giveitem pot_strength3 %player%", "mobcoins give %player% 55"],
      };
    case 50:
      return {
        name: "&6&lSpring Set Box",
        icon: "CHEST",
        cmds: ["giveitem setbox_spring %player%"],
      };
    case 60:
      return {
        name: "&6&lParkour Key",
        icon: "TRIPWIRE_HOOK",
        cmds: ["crate key %player% parkour 1"],
      };
    case 70:
      return {
        name: "&6&lEvent & Spring Keys",
        icon: "TRIPWIRE_HOOK",
        cmds: [
          "crate key %player% event 1",
          "crate key %player% spring 1",
        ],
      };
    case 80:
      return {
        name: "&6&lSpring Key",
        icon: "TRIPWIRE_HOOK",
        cmds: ["crate key %player% spring 1", "mobcoins give %player% 65"],
      };
    case 90:
      return {
        name: "&6&lMobCoin Reserve",
        icon: "GOLD_INGOT",
        cmds: ["mobcoins give %player% 80"],
      };
    default:
      return null;
  }
}

const PREM_FIVE_ITEMS = [
  {
    cmd: "giveitem pot_strength2_burst %player%",
    name: "&6&lTitan Stimulant",
    icon: "POTION",
  },
  {
    cmd: "giveitem pot_hyper %player%",
    name: "&6&lAPEX Stim",
    icon: "POTION",
  },
  {
    cmd: "giveitem combatweb %player%",
    name: "&6&lCombat Web",
    icon: "WEB",
  },
  {
    cmd: "giveitem rarecombatweb %player%",
    name: "&6&lReinforced Web",
    icon: "WEB",
  },
  {
    cmd: "giveitem book_common %player%",
    name: "&6&lCommon Enchant",
    icon: "BOOK",
  },
];

export function premiumReward(level) {
  if (level === MAX_LEVEL) {
    return bundle("&6&lAPEX+ Ultimate Grand Prize", "NETHER_STAR", [
      "crate key %player% apex 1",
      "giveitem set_immortal_random %player%",
      "giveitem voucher_apex_monthly %player%",
      "eco give %player% 5000",
      "mobcoins give %player% 250",
    ]);
  }
  if (level === 100) {
    return bundle("&6&lAPEX+ Grand Prize", "NETHER_STAR", [
      "crate key %player% apex 1",
      "giveitem voucher_apex_monthly %player%",
      "eco give %player% 3000",
      "mobcoins give %player% 120",
    ]);
  }
  if (level % 50 === 0) {
    return bundle("&6&lTier " + level + " Premium Cache", "TRIPWIRE_HOOK", [
      "crate key %player% event 1",
      "crate key %player% spring 1",
      "mobcoins give %player% " + (level === 50 ? 70 : 90),
      "eco give %player% " + (level === 50 ? 800 : 1000),
    ]);
  }
  if (level % 25 === 0) {
    return bundle("&6&lTier " + level + " Premium Bundle", "TRIPWIRE_HOOK", [
      "crate key %player% kill 1",
      "mobcoins give %player% " + (50 + Math.floor(level / 5)),
      "eco give %player% " + Math.min(900, 600 + level),
    ]);
  }
  if (level % 10 === 0) {
    const extra = premiumDecadeExtras(level);
    const cmds = [...extra.cmds];
    cmds.push("eco give %player% " + Math.min(600, 350 + level));
    if (level <= 100) {
      cmds.push("mobcoins give %player% " + (40 + Math.floor(level / 4)));
    }
    return bundle(extra.name, extra.icon, cmds);
  }
  if (level % 5 === 0) {
    const slot = PREM_FIVE_ITEMS[(Math.floor(level / 5) - 1) % PREM_FIVE_ITEMS.length];
    return bundle(slot.name, slot.icon, [
      slot.cmd,
      "mobcoins give %player% " + (22 + Math.floor(level / 8)),
      "eco give %player% " + Math.min(200, 100 + Math.floor(level / 5)),
    ]);
  }

  const mod = level % 3;
  if (mod === 0) {
    return bundle("&6&lMobCoin Boost", "GOLD_INGOT", [
      "mobcoins give %player% " + (18 + Math.floor(level / 8)),
    ]);
  }
  if (mod === 1) {
    return bundle("&6&lPremium Stipend", "GOLD_NUGGET", [
      "eco give %player% " + smallPremEco(level),
    ]);
  }
  const pot =
    (Math.floor(level / 3) % 2 === 0)
      ? "giveitem pot_strength2_burst %player%"
      : "giveitem pot_hyper %player%";
  return bundle("&6&lCombat Consumable", "POTION", [pot]);
}
