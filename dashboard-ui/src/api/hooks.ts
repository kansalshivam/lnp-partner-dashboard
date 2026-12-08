import { useQuery } from "@tanstack/react-query";
import { api, type Period } from "./client";
import { registryRows, resolve, useSelection, type ScopeParams } from "../model/selection";

// The service caches each answer for 5 minutes; the pages keep theirs as long, and refetch when the window regains
// focus after that. Retries are off for 403/404 (the answer will not change) and twice for the rest.
const fiveMinutes = 5 * 60 * 1000;
const retry = (count: number, err: unknown) =>
  !(err instanceof Error && "status" in err && [401, 403, 404].includes((err as { status: number }).status)) &&
  count < 2;

export const useMe = () => useQuery({ queryKey: ["me"], queryFn: api.me, staleTime: fiveMinutes, retry });
export const useSettings = () =>
  useQuery({ queryKey: ["settings"], queryFn: api.settings, staleTime: fiveMinutes, retry });

/** eGov's instance list (instance, partner, environment) as the login sees it, never narrowed by the page's choice. */
export const useRegistry = () =>
  useQuery({ queryKey: ["registry"], queryFn: () => api.figure("A08", "30"), staleTime: fiveMinutes, retry });

/** The page's partner and environment choice as request parameters; ready once the instance list is known. */
export function useScope(): { params?: ScopeParams; ready: boolean } {
  const sel = useSelection();
  const reg = useRegistry();
  if (sel.partner === "all" && sel.env === "all") return { ready: true };
  if (!reg.data) return { ready: false };
  const params = resolve(sel, registryRows(reg.data));
  return { params, ready: !params || params.instances.length > 0 };
}

export const useFigure = (id: string, period: Period = "30") => {
  const s = useScope();
  return useQuery({
    queryKey: ["figure", id, period, s.params?.key ?? "all"],
    queryFn: () => api.figure(id, period, s.params),
    enabled: s.ready,
    staleTime: fiveMinutes,
    retry,
  });
};

export const useDetail = (id: "accounts" | "services" | "service_steps", account?: string) => {
  const s = useScope();
  return useQuery({
    queryKey: ["detail", id, account ?? "", s.params?.key ?? "all"],
    queryFn: () => api.detail(id, account, s.params),
    enabled: s.ready,
    staleTime: fiveMinutes,
    retry,
  });
};
