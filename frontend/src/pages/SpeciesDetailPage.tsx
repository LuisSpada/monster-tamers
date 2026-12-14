import { useCallback } from "react";
import { Link, useParams } from "react-router-dom";
import { ArrowLeft } from "lucide-react";
import { paths } from "../app/paths";
import { useServices } from "../api/useServices";
import { nullIfNotFound } from "../api/errors";
import { PageHeader } from "../components/common/PageHeader";
import { EmptyState, ErrorState, LoadingState } from "../components/game/AsyncState";
import { ClassBadge } from "../components/game/ClassBadge";
import { MonsterAvatar } from "../components/game/MonsterAvatar";
import { PageContainer } from "../components/game/PageContainer";
import { Panel } from "../components/game/Panel";
import { StatBars } from "../components/game/StatBars";
import { btnPrimary, linkCls } from "../components/game/styles";
import { CLASS_INFO } from "../domain/classInfo";
import { Fireflies } from "../components/game/fx/Fireflies";
import { CLASS_AURA, CLASS_TINT } from "../components/game/fx/fx";
import { useAsync } from "../hooks/useAsync";
import { cn } from "../lib/utils";

export function SpeciesDetailPage() {
  const { speciesId = "" } = useParams();
  return <SpeciesDetailView key={speciesId} speciesId={speciesId} />;
}

function SpeciesDetailView({ speciesId }: { speciesId: string }) {
  const { monsters } = useServices();
  const load = useCallback(() => monsters.getSpecies(speciesId).catch(nullIfNotFound), [monsters, speciesId]);
  const { state, reload } = useAsync(load);

  const species = state.status === "success" ? state.data : null;

  return (
    <>
      <PageHeader title={species ? species.name : "Monster species"} description="Inspect the base stats, skill and trait of this species." />
      <PageContainer>
        <Link to={paths.monsters} className={`${linkCls} inline-flex items-center gap-1 text-sm`}>
          <ArrowLeft className="h-4 w-4" aria-hidden /> Back to monsters
        </Link>

        {state.status === "loading" && <LoadingState label="Loading monster species…" />}
        {state.status === "error" && <ErrorState message={state.message} onRetry={reload} />}
        {state.status === "success" && !species && (
          <EmptyState
            title="Monster species not found"
            description="This monster species does not exist."
            action={<Link to={paths.monsters} className={btnPrimary}>Go to all monsters</Link>}
          />
        )}
        {species && (
          <>
            <Panel className={cn("relative overflow-hidden bg-gradient-to-br to-card/90", CLASS_TINT[species.monsterClass])}>
              <Fireflies count={9} />
              <div className="relative flex flex-col gap-5 sm:flex-row sm:items-center">
                <MonsterAvatar
                  monsterClass={species.monsterClass}
                  speciesName={species.name}
                  variant={species.avatarVariant}
                  size="lg"
                  label={`${species.name}, ${species.monsterClass}`}
                  className={cn("animate-float", CLASS_AURA[species.monsterClass])}
                />
                <div className="min-w-0 flex-1 space-y-3">
                  <div className="flex flex-wrap items-center gap-3">
                    <h2 className="font-pixel text-2xl font-bold">{species.name}</h2>
                    <ClassBadge monsterClass={species.monsterClass} showLabel />
                  </div>
                  <p className="text-sm text-muted">
                    {CLASS_INFO[species.monsterClass].role} · {CLASS_INFO[species.monsterClass].description}
                  </p>
                </div>
              </div>
            </Panel>

            <div className="grid animate-rise items-stretch gap-5 [animation-delay:120ms] lg:grid-cols-2">
              <Panel title="Base statistics">
                <StatBars stats={species.baseStats} />
              </Panel>
              <div className="grid gap-5">
                <Panel title="Skill">
                  <p className="font-medium">{species.skill.name}</p>
                  <p className="mt-1 text-sm text-muted">{species.skill.description}</p>
                </Panel>
                <Panel title="Trait">
                  <p className="font-medium">{species.trait.name}</p>
                  <p className="mt-1 text-sm text-muted">{species.trait.description}</p>
                </Panel>
              </div>
            </div>
          </>
        )}
      </PageContainer>
    </>
  );
}
