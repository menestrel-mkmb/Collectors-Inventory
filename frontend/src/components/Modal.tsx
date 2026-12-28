import { ReactNode, useEffect, useId, useRef } from 'react';

interface ModalProps {
  open: boolean;
  onClose: () => void;
  title: string;
  description?: ReactNode;
  children: ReactNode;
  footer?: ReactNode;
  size?: 'sm' | 'md' | 'lg';
  className?: string;
  preventDismiss?: boolean;
  describeBody?: boolean;
}

export function Modal({
  open,
  onClose,
  title,
  description,
  children,
  footer,
  size = 'md',
  className = '',
  preventDismiss = false,
  describeBody = false,
}: ModalProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const previousFocus = useRef<HTMLElement | null>(null);
  const titleId = useId();
  const descriptionId = useId();
  const bodyId = useId();

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;
    if (open) {
      if (!dialog.open) {
        previousFocus.current = document.activeElement as HTMLElement | null;
        dialog.showModal();
        document.body.classList.add('modal-open');
        window.requestAnimationFrame(() => {
          const auto = dialog.querySelector<HTMLElement>('[data-autofocus]');
          const first = dialog.querySelector<HTMLElement>(
            'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])',
          );
          (auto ?? first ?? dialog).focus();
        });
      }
    } else if (dialog.open) {
      dialog.close();
    }
  }, [open]);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;
    const handleClose = () => {
      document.body.classList.remove('modal-open');
      const target = previousFocus.current;
      previousFocus.current = null;
      if (target && document.contains(target)) {
        window.setTimeout(() => target.focus(), 0);
      }
    };
    dialog.addEventListener('close', handleClose);
    return () => {
      dialog.removeEventListener('close', handleClose);
      if (dialog.open) dialog.close();
      document.body.classList.remove('modal-open');
    };
  }, []);

  return (
    <dialog
      ref={dialogRef}
      className={`modal modal-${size} ${className}`.trim()}
      aria-labelledby={titleId}
      aria-describedby={description ? descriptionId : describeBody ? bodyId : undefined}
      onCancel={(event) => {
        event.preventDefault();
        if (!preventDismiss) onClose();
      }}
      onClick={(event) => {
        if (event.target === dialogRef.current && !preventDismiss) onClose();
      }}
    >
      {open && (
        <div className="modal-panel">
          <div className="modal-header">
            <div>
              <h2 id={titleId} className="modal-title">
                {title}
              </h2>
              {description && (
                <div id={descriptionId} className="modal-description">
                  {description}
                </div>
              )}
            </div>
            <button
              type="button"
              className="icon-btn modal-close"
              aria-label="Fechar diálogo"
              disabled={preventDismiss}
              title={preventDismiss ? 'Salve ou use Cancelar para fechar' : undefined}
              onClick={onClose}
            >
              ×
            </button>
          </div>
          <div className="modal-body" id={bodyId}>
            {children}
          </div>
          {footer && <div className="modal-footer">{footer}</div>}
        </div>
      )}
    </dialog>
  );
}
