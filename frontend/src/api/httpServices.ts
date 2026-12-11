import type { Services } from "./contracts";
import { endpoints } from "./endpoints";
import { createHttpClient } from "./httpClient";
import type {
  BattleEvent,
  BattleOutcome,
  BattleParticipant,
  BattleResult,
  BattleSummary,
  Egg,
  Encounter,
  LevelUp,
  Monster,
  MonsterSpecies,
  PlayerProgress,
  TeamState,
  XpAward,
} from "../domain/types";

interface BackendBattleResult {
  id: string;
  encounterId: string;
  encounterName: string;
  finalBoss: boolean;
  playedAt: string;
  outcome: BattleOutcome;
  rounds: number;
  participants: BattleParticipant[];
  rewards: {
    xp?: XpAward[];
    levelUps?: LevelUp[];
    egg: Egg | null;
  };
  events: BattleEvent[];
}

function toBattleResult(
  response: BackendBattleResult,
): BattleResult {
  return {
    id: response.id,
    encounterId: response.encounterId,
    encounterName: response.encounterName,
    isFinalBoss: response.finalBoss,
    playedAt: response.playedAt,
    outcome: response.outcome,
    rounds: response.rounds,
    participants: response.participants,
    events: response.events,
    rewards: {
      // Battles saved before XP was persisted have no xp/levelUps fields.
      xp: response.rewards.xp ?? [],
      levelUps: response.rewards.levelUps ?? [],
      egg: response.rewards.egg,
      finalBossDefeated:
        response.outcome === "victory" &&
        response.finalBoss,
    },
  };
}

/**
 * Real service implementation backed by the API Gateway.
 *
 * DTO-to-domain mapping is performed here whenever the backend
 * representation differs from the frontend domain representation.
 */
export function createHttpServices(
  baseUrl: string,
): Services {
  const http = createHttpClient(baseUrl);

  return {
    players: {
      getProgress: () =>
        http.get<PlayerProgress>(
          endpoints.playerProgress,
        ),
    },

    monsters: {
      listMonsters: () =>
        http.get<Monster[]>(
          endpoints.monsters,
        ),

      listSpecies: () =>
        http.get<MonsterSpecies[]>(
          endpoints.monsterSpecies,
        ),

      getSpecies: (speciesId) =>
        http.get<MonsterSpecies>(
          endpoints.species(speciesId),
        ),

      getMonster: (monsterId) =>
        http.get<Monster>(
          endpoints.monster(monsterId),
        ),

      spendStatPoint: (
        monsterId,
        stat,
      ) =>
        http.post<Monster>(
          endpoints.spendStatPoint(
            monsterId,
          ),
          { stat },
        ),
    },

    teams: {
      getTeam: () =>
        http.get<TeamState>(
          endpoints.team,
        ),

      saveTeam: (monsterIds) =>
        http.put<TeamState>(
          endpoints.team,
          { monsterIds },
        ),
    },

    encounters: {
      listEncounters: () =>
        http.get<Encounter[]>(
          endpoints.encounters,
        ),

      getEncounter: (encounterId) =>
        http.get<Encounter>(
          endpoints.encounter(
            encounterId,
          ),
        ),
    },

    battles: {
      startBattle: async (
        encounterId,
        monsterIds,
      ) => {
        const response =
          await http.post<BackendBattleResult>(
            endpoints.startBattle(
              encounterId,
            ),
            {
              monsterIds,
            },
          );

        return toBattleResult(response);
      },
    },

    history: {
      listBattles: () =>
        http.get<BattleSummary[]>(
          endpoints.battles,
        ),

      getBattle: async (battleId) => {
        const response =
          await http.get<BackendBattleResult>(
            endpoints.battle(battleId),
          );

        return toBattleResult(response);
      },
    },
  };
}