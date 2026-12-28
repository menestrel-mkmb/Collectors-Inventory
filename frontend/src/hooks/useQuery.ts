import { useCallback, useEffect, useRef, useState } from 'react';

export interface QueryState<T> {
  data: T | null;
  loading: boolean;
  error: Error | null;
  reload: () => void;
  setData: (updater: T | ((previous: T | null) => T | null)) => void;
}

export function useQuery<T>(loader: () => Promise<T>, deps: unknown[]): QueryState<T> {
  const [data, setDataState] = useState<T | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<Error | null>(null);
  const [version, setVersion] = useState(0);
  const loaderRef = useRef(loader);
  loaderRef.current = loader;

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    loaderRef
      .current()
      .then((result) => {
        if (!active) return;
        setDataState(result);
        setLoading(false);
      })
      .catch((err: unknown) => {
        if (!active) return;
        setError(err instanceof Error ? err : new Error(String(err)));
        setLoading(false);
      });
    return () => {
      active = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, version]);

  const reload = useCallback(() => setVersion((value) => value + 1), []);
  const setData = useCallback(
    (updater: T | ((previous: T | null) => T | null)) => {
      setDataState((previous) =>
        typeof updater === 'function'
          ? (updater as (prev: T | null) => T | null)(previous)
          : updater,
      );
    },
    [],
  );

  return { data, loading, error, reload, setData };
}

export function usePageTitle(title: string): void {
  useEffect(() => {
    document.title = title ? `${title} · Inventário` : 'Inventário';
  }, [title]);
}
