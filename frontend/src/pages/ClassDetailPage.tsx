import { useCallback } from "react";
import { Link, useParams } from "react-router-dom";
import { ArrowLeft } from "lucide-react";
import { paths } from "../app/paths";
import { useServices } from "../api/useServices";
import { PageHeader } from "../components/common/PageHeader";
import { EmptyState, ErrorState, LoadingState } from "../components/game/AsyncState";
import { ClassBadge } from "../components/game/ClassBadge";
import { MonsterSpeciesCard } from "../components/game/MonsterSpeciesCard";
import { PageContainer } from "../components/game/PageContainer";
import { Panel } from "../components/game/Panel";
import { btnPrimary, linkCls } from "../components/game/styles";
import { CLASS_INFO, STAT_LABELS, STAT_POINT_INCREMENT } from "../domain/classInfo";
import { MAX_LEVEL, MONSTER_CLASSES, STAT_KEYS, type MonsterClass } from "../domain/types";
import { CLASS_TINT } from "../components/game/fx/fx";
import { useAsync } from "../hooks/useAsync";
import { cn } from "../lib/utils";

function isMonsterClass(value: string): value is MonsterClass {
  return (MONSTER_CLASSES as readonly string[]).includes(value);
}

export function ClassDetailPage() {
  const { monsterClass = "" } = useParams();

  if (!isMonsterClass(monsterClass)) {
    return (
      <>
        <PageHeader title="Monster class" description="Learn what a monster class is good at and how it progresses." />
        <PageContainer>
          <EmptyState
            title="Monster class not found"
            description="This monster class does not exist."
            action={<Link to={paths.collection} className={btnPrimary}>Go to your collection</Link>}
          />
        </PageContainer>
      </>
    );
  }

  return <ClassDetailView key={monsterClass} monsterClass={monsterClass} />;
}

function ClassDetailView({ monsterClass }: { monsterClass: MonsterClass }) {
  const { monsters } = useServices();
  const load = useCallback(async () => {
    const [species, owned] = await Promise.all([monsters.listSpecies(), monsters.listMonsters()]);
    return {
      species: species.filter((s) => s.monsterClass === monsterClass),
      owned: owned.filter((m) => m.monsterClass === monsterClass),
    };
  }, [monsters, monsterClass]);
  const { state, reload } = useAsync(load);

  const info = CLASS_INFO[monsterClass];

  return (
    <>
      <PageHeader title={`${monsterClass} class`} description="Learn what this class is good at and how its monsters progress." />
      <PageContainer>
        <Link to={paths.collection} className={`${linkCls} inline-flex items-center gap-1 text-sm`}>
          <ArrowLeft className="h-4 w-4" aria-hidden /> Back to collection
        </Link>

        <Panel className={cn("bg-gradient-to-br to-card/90", CLASS_TINT[monsterClass])}>
          <div className="flex flex-wrap items-center gap-3">
            <h2 className="font-pixel text-2xl font-bold">{monsterClass}</h2>
            <ClassBadge monsterClass={monsterClass} showLabel />
          </div>
          <p className="mt-2 text-sm">
            <span className="font-semibold">Role: {info.role}.</span> <span className="text-muted">{info.description}</span>
          </p>
        </Panel>

        <Panel title="Progression">
          <p className="text-sm">
            {monsterClass} monsters level up to level {MAX_LEVEL}. Reaching the next level takes 100 XP for every current level.
          </p>
          <p className="mt-2 text-sm">Every level up gives one stat point to spend on:</p>
          <ul className="mt-2 flex flex-wrap gap-2 text-sm">
            {STAT_KEYS.map((stat) => (
              <li key={stat} className="rounded-lg border border-line bg-inset/60 px-3 py-1">
                +{STAT_POINT_INCREMENT[stat]} {STAT_LABELS[stat]}
              </li>
            ))}
          </ul>
        </Panel>

        {state.status === "loading" && <LoadingState label="Loading class details…" />}
        {state.status === "error" && <ErrorState message={state.message} onRetry={reload} />}
        {state.status === "success" && (
          <>
            <Panel title={`Your ${monsterClass} monsters`}>
              {state.data.owned.length === 0 ? (
                <p className="text-sm text-muted">You have no {monsterClass} monsters yet.</p>
              ) : (
                <ul className="space-y-2">
                  {state.data.owned.map((m) => (
                    <li key={m.id}>
                      <Link
                        to={paths.monster(m.id)}
                        className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-line bg-inset/60 px-3 py-2 text-sm hover:border-accent"
                      >
                        <span className="font-medium">{m.name}</span>
                        <span className="text-muted">
                          Lv. {m.level} / {MAX_LEVEL} · {m.pendingPoints} unspent {m.pendingPoints === 1 ? "point" : "points"}
                        </span>
                      </Link>
                    </li>
                  ))}
                </ul>
              )}
            </Panel>

            <section aria-label={`${monsterClass} species`} className="space-y-3">
              <h2 className="font-pixel text-lg font-semibold">Species</h2>
              <ul className="grid items-stretch gap-5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
                {state.data.species.map((s) => (
                  <li key={s.id}>
                    <MonsterSpeciesCard species={s} />
                  </li>
                ))}
              </ul>
            </section>
          </>
        )}
      </PageContainer>
    </>
  );
}
