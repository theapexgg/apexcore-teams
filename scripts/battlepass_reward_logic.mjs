/**
 * Shared battle pass reward logic (S3 scarce free / Spring-tier premium).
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
  return Math.min(80, 40 + Math.floor(level / 4));
}

function tinyFreeEco(level) {
  return Math.min(50, 25 + Math.floor(level / 5));
}

function smallPremEco(level) {
  return Math.min(100, 50 + Math.floor(level / 4));
}

export function freeReward(level) {
  if (level === MAX_LEVEL) {
    return bundle("&6&lUltimate Season Capstone", "EMERALD_BLOCK", [
      "crate key %player% event 1",
      "crate key %player% spring 1",
      "crate key %player% parkour 1",
      "eco give %player% 1500",
    ]);
  }
  if (level === 100) {
    return bundle("&6&lSeason Capstone", "EMERALD", [
      "crate key %player% event 1",
      "crate key %player% spring 1",
      "eco give %player% 1000",
    ]);
  }
  if (level % 50 === 0) {
    return bundle("&e&lTier " + level + " Bounty", "TRIPWIRE_HOOK", [
      "crate key %player% spring 1",
      "giveitem xpbottle_5k %player%",
      "eco give %player% " + (level === 50 ? 700 : 900),
    ]);
  }
  if (level % 25 === 0) {
    return bundle("&e&lTier " + level + " Cache", "TRIPWIRE_HOOK", [
      "crate key %player% vote 1",
      "crate key %player% kill 1",
      "eco give %player% " + Math.min(700, 400 + level),
    ]);
  }
  if (level % 10 === 0) {
    return bundle("&e&lTier " + level + " Milestone", "TRIPWIRE_HOOK", [
      "crate key %player% " + freeDecadeKey(level) + " 1",
      "eco give %player% " + Math.min(200, 120 + Math.floor(level / 2)),
    ]);
  }
  if (level % 5 === 0) {
    const xp = (level / 5) % 2 === 0;
    return bundle(
      xp ? "&7&lXP Booster" : "&7&lCombat Utility Bundle",
      xp ? "EXP_BOTTLE" : "WEB",
      [
        xp ? "giveitem xpbottle_5k %player%" : "giveitem combatweb %player%",
        "eco give %player% " + Math.min(100, 50 + Math.floor(level / 4)),
      ]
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
          name: "&d&lDrip Piece",
          icon: "DIAMOND_CHESTPLATE",
          cmds: ["giveitem setp4u3_immortal_random %player%"],
        };
      case 80:
        return {
          name: "&e&lSpecial Kit Voucher",
          icon: "PAPER",
          cmds: ["giveitem voucher_special_kit %player%"],
        };
      case 90:
        return {
          name: "&6&lEvent Key Cache",
          icon: "TRIPWIRE_HOOK",
          cmds: [
            "crate key %player% event 1",
            "giveitem kill_money_booster %player%",
            "mobcoins give %player% 75",
          ],
        };
      default:
        return { name: "&6&lPremium Milestone", icon: "TRIPWIRE_HOOK", cmds: [] };
    }
  }

  switch (cycle) {
    case 10:
      return {
        name: "&6&lEnchant Resupply",
        icon: "BOOK",
        cmds: [
          "giveitem book_rare %player%",
          "giveitem book_common %player%",
          "mobcoins give %player% 45",
        ],
      };
    case 20:
      return {
        name: "&c&lArsenal Piece",
        icon: "DIAMOND_CHESTPLATE",
        cmds: ["giveitem setp4u3_blackbeard_random %player%"],
      };
    case 30:
      return {
        name: "&6&lLegendary Tome",
        icon: "BOOK",
        cmds: ["giveitem book_legendary %player%"],
      };
    case 40:
      return {
        name: "&6&lRage Serum Pack",
        icon: "POTION",
        cmds: ["giveitem pot_strength3 %player%", "mobcoins give %player% 55"],
      };
    case 50:
      return {
        name: "&9&lShrine Piece",
        icon: "DIAMOND_CHESTPLATE",
        cmds: ["giveitem setp4u3_aether_random %player%"],
      };
    case 60:
      return {
        name: "&6&lCheetah Pet (Lv.1)",
        icon: "SKULL_ITEM",
        cmds: ["pet give %player% cheetah 1"],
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
        name: "&a&lSerpent Weekly Voucher",
        icon: "PAPER",
        cmds: ["giveitem voucher_serpent_weekly %player%"],
      };
    case 90:
      return {
        name: "&6&lRhino Pet (Lv.1)",
        icon: "SKULL_ITEM",
        cmds: ["pet give %player% rhino 1"],
      };
    default:
      return { name: "&6&lPremium Milestone", icon: "TRIPWIRE_HOOK", cmds: [] };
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
    name: "&6&lRare Combat Web",
    icon: "WEB",
  },
  {
    cmd: "giveitem book_common %player%",
    name: "&6&lCommon Enchant",
    icon: "BOOK",
  },
  {
    cmd: "giveitem rename %player%",
    name: "&b&lRename Token",
    icon: "PAPER",
  },
  {
    cmd: "giveitem money_pouch_small %player%",
    name: "&a&lSmall Money Pouch",
    icon: "ENDER_CHEST",
  },
];

export function premiumReward(level) {
  if (level === MAX_LEVEL) {
    return bundle("&6&lAPEX+ Ultimate Grand Prize", "NETHER_STAR", [
      "crate key %player% apex 1",
      "giveitem setp4u3_immortal_random %player%",
      "giveitem setp4u3_oblivion_random %player%",
      "giveitem voucher_apex_weekly %player%",
      "eco give %player% 2000",
      "mobcoins give %player% 250",
    ]);
  }
  if (level === 100) {
    return bundle("&6&lAPEX+ Grand Prize", "NETHER_STAR", [
      "crate key %player% apex 1",
      "giveitem setp4u3_blackbeard_random %player%",
      "giveitem voucher_apex_weekly %player%",
      "eco give %player% 1500",
      "mobcoins give %player% 120",
    ]);
  }
  if (level % 50 === 0) {
    if (level === 50) {
      return bundle("&6&lTier 50 Premium Cache", "TRIPWIRE_HOOK", [
        "crate key %player% event 1",
        "crate key %player% spring 1",
        "giveitem vault_unlocker %player%",
        "mobcoins give %player% 70",
        "eco give %player% 800",
      ]);
    }
    return bundle("&6&lTier 150 Premium Cache", "TRIPWIRE_HOOK", [
      "crate key %player% event 1",
      "crate key %player% spring 1",
      "giveitem setp4u3_aether_random %player%",
      "mobcoins give %player% 90",
      "eco give %player% 900",
    ]);
  }
  if (level % 25 === 0) {
    return bundle("&6&lTier " + level + " Premium Bundle", "TRIPWIRE_HOOK", [
      "crate key %player% kill 1",
      "crate key %player% vote 1",
      "mobcoins give %player% " + (50 + Math.floor(level / 5)),
      "eco give %player% " + Math.min(500, 300 + Math.floor(level / 2)),
    ]);
  }
  if (level % 10 === 0) {
    const extra = premiumDecadeExtras(level);
    const cmds = [...extra.cmds];
    cmds.push("eco give %player% " + Math.min(300, 180 + Math.floor(level / 2)));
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
      "eco give %player% " + Math.min(150, 80 + Math.floor(level / 5)),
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
    Math.floor(level / 3) % 2 === 0
      ? "giveitem pot_strength2_burst %player%"
      : "giveitem pot_hyper %player%";
  return bundle("&6&lCombat Consumable", "POTION", [pot]);
}
