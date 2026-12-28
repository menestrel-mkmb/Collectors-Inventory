import { KeyboardEvent, useEffect, useMemo, useRef, useState } from 'react';
import { api, ApiClientError, errorMessage } from '../api/client';
import type { Tag } from '../types';
import { normalizeTagName } from '../lib/format';

interface CreatableTagInputProps {
  id: string;
  value: number[];
  onChange: (ids: number[]) => void;
  invalid?: boolean;
  describedBy?: string;
  disabled?: boolean;
}

interface OptionItem {
  key: string;
  label: string;
  kind: 'tag' | 'create';
  tag?: Tag;
  createName?: string;
}

export function CreatableTagInput({
  id,
  value,
  onChange,
  invalid,
  describedBy,
  disabled = false,
}: CreatableTagInputProps) {
  const [tags, setTags] = useState<Tag[]>([]);
  const [query, setQuery] = useState('');
  const [open, setOpen] = useState(false);
  const [activeIndex, setActiveIndex] = useState(-1);
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [tagsLoading, setTagsLoading] = useState(true);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    let active = true;
    api
      .listTags()
      .then((result) => {
        if (active) {
          setTags(result);
          setTagsLoading(false);
        }
      })
      .catch((err: unknown) => {
        if (active) {
          setTagsLoading(false);
          setError(`Não foi possível carregar as tags: ${errorMessage(err)}`);
        }
      });
    return () => {
      active = false;
    };
  }, []);

  const normalizedQuery = normalizeTagName(query);
  const selected = useMemo(() => new Set(value), [value]);

  const options = useMemo<OptionItem[]>(() => {
    const lower = normalizedQuery.toLowerCase();
    const matches = tags
      .filter((tag) => !selected.has(tag.id))
      .filter((tag) => lower === '' || tag.name.toLowerCase().includes(lower))
      .sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'))
      .slice(0, 30)
      .map<OptionItem>((tag) => ({ key: `tag-${tag.id}`, label: tag.name, kind: 'tag', tag }));
    const exactExists = tags.some((tag) => tag.name.toLowerCase() === lower);
    if (normalizedQuery !== '' && !exactExists) {
      matches.push({
        key: 'create',
        label: `Criar tag "${normalizedQuery}"`,
        kind: 'create',
        createName: normalizedQuery,
      });
    }
    return matches;
  }, [tags, selected, normalizedQuery]);

  useEffect(() => {
    setActiveIndex((index) => {
      if (index < 0) return -1;
      return Math.min(index, Math.max(0, options.length - 1));
    });
  }, [options.length]);

  const addTag = (tagId: number) => {
    if (!selected.has(tagId)) onChange([...value, tagId]);
    setQuery('');
    setOpen(false);
    setActiveIndex(-1);
    setError(null);
    inputRef.current?.focus();
  };

  const selectOption = async (option: OptionItem) => {
    if (creating) return;
    if (option.kind === 'tag' && option.tag) {
      addTag(option.tag.id);
      return;
    }
    if (option.kind === 'create' && option.createName) {
      const name = option.createName;
      setCreating(true);
      setError(null);
      try {
        const created = await api.createTag(name);
        setTags((current) =>
          current.some((tag) => tag.id === created.id) ? current : [...current, created],
        );
        addTag(created.id);
      } catch (err) {
        if (err instanceof ApiClientError && err.code === 'TAG_EXISTS') {
          const detail = err.details.find((item) => item.field === 'name');
          const existing = detail?.existing as { id?: number; name?: string } | undefined;
          if (existing && typeof existing.id === 'number') {
            const tag: Tag = { id: existing.id, name: existing.name ?? name };
            setTags((current) =>
              current.some((item) => item.id === tag.id) ? current : [...current, tag],
            );
            addTag(tag.id);
          } else {
            try {
              const fresh = await api.listTags(name);
              setTags(fresh);
              const found = fresh.find((tag) => tag.name.toLowerCase() === name.toLowerCase());
              if (found) addTag(found.id);
            } catch (listError) {
              setError(errorMessage(listError));
            }
          }
        } else {
          setError(errorMessage(err));
        }
      } finally {
        setCreating(false);
      }
    }
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      if (!open) {
        setOpen(true);
        setActiveIndex(0);
      } else if (options.length > 0) {
        setActiveIndex((index) => (index < 0 ? 0 : (index + 1) % options.length));
      }
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      setOpen(true);
      if (options.length > 0) {
        setActiveIndex((index) =>
          index < 0 ? options.length - 1 : (index - 1 + options.length) % options.length,
        );
      }
    } else if (event.key === 'Enter') {
      event.preventDefault();
      if (open && activeIndex >= 0 && options[activeIndex]) {
        void selectOption(options[activeIndex]);
      } else if (normalizedQuery !== '') {
        const lower = normalizedQuery.toLowerCase();
        const exact = tags.find((tag) => tag.name.toLowerCase() === lower);
        if (exact) {
          void selectOption({ key: `tag-${exact.id}`, label: exact.name, kind: 'tag', tag: exact });
        } else if (options[0]) {
          void selectOption(options[0]);
        }
      }
    } else if (event.key === 'Escape') {
      setOpen(false);
      setActiveIndex(-1);
    } else if (event.key === 'Backspace' && query === '' && value.length > 0) {
      onChange(value.slice(0, -1));
      inputRef.current?.focus();
    }
  };

  const removeTag = (tagId: number) => {
    onChange(value.filter((idValue) => idValue !== tagId));
    inputRef.current?.focus();
  };

  const listboxId = `${id}-listbox`;
  const activeOption = open && activeIndex >= 0 ? options[activeIndex] : null;
  const expanded = open && options.length > 0;

  return (
    <div className="tag-input">
      <div
        className={`tag-input-box ${invalid ? 'is-invalid' : ''}`}
        onClick={() => inputRef.current?.focus()}
      >
        {value.map((tagId) => {
          const tag = tags.find((candidate) => candidate.id === tagId);
          const name = tag?.name ?? `tag #${tagId}`;
          return (
            <span className="tag-chip" key={tagId}>
              {name}
              <button
                type="button"
                className="tag-chip-remove"
                aria-label={`Remover tag ${name}`}
                disabled={disabled}
                onClick={(event) => {
                  event.stopPropagation();
                  removeTag(tagId);
                }}
              >
                ×
              </button>
            </span>
          );
        })}
        <input
          ref={inputRef}
          id={id}
          className="tag-input-field"
          role="combobox"
          aria-autocomplete="list"
          aria-expanded={expanded}
          aria-controls={listboxId}
          aria-activedescendant={activeOption ? `${listboxId}-opt-${activeIndex}` : undefined}
          aria-invalid={invalid || undefined}
          aria-describedby={describedBy}
          value={query}
          disabled={disabled}
          autoComplete="off"
          placeholder={value.length === 0 ? 'Buscar ou criar tag…' : 'Adicionar tag…'}
          onFocus={() => setOpen(true)}
          onChange={(event) => {
            setQuery(event.target.value);
            setOpen(true);
            setActiveIndex(-1);
          }}
          onKeyDown={handleKeyDown}
          onBlur={() => {
            window.setTimeout(() => setOpen(false), 120);
          }}
        />
      </div>
      {tagsLoading && <p className="field-hint">Carregando tags…</p>}
      {expanded && (
        <ul id={listboxId} className="tag-listbox" role="listbox" aria-label="Sugestões de tags">
          {options.map((option, index) => (
            <li
              key={option.key}
              id={`${listboxId}-opt-${index}`}
              role="option"
              aria-selected={index === activeIndex}
              className={`tag-option ${index === activeIndex ? 'is-active' : ''} ${
                option.kind === 'create' ? 'is-create' : ''
              }`}
              onMouseDown={(event) => event.preventDefault()}
              onMouseEnter={() => setActiveIndex(index)}
              onClick={() => void selectOption(option)}
            >
              {option.label}
            </li>
          ))}
        </ul>
      )}
      {creating && <p className="field-hint">Criando tag…</p>}
      {error && (
        <p className="field-error" role="alert">
          {error}
        </p>
      )}
    </div>
  );
}
