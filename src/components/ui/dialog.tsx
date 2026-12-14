import { X } from '@phosphor-icons/react'
import type { ComponentProps } from 'react'
import * as DialogPrimitive from '@radix-ui/react-dialog'
import { playGlide } from '../../lib/uiSound'


export const Dialog = DialogPrimitive.Root
export const DialogTrigger = DialogPrimitive.Trigger
export const DialogTitle = DialogPrimitive.Title
export const DialogDescription = DialogPrimitive.Description
export const DialogClose = DialogPrimitive.Close

export function DialogContent({ className = '', children, showCloseButton = true, onOpenAutoFocus, ...props }: ComponentProps<typeof DialogPrimitive.Content> & { showCloseButton?: boolean }) {
  return <DialogPrimitive.Portal>
    <DialogPrimitive.Overlay className="ui-overlay" data-lenis-prevent />
    {/* A soft rising note as the panel grows open (35f: every new motion has its sound). */}
    <DialogPrimitive.Content className={`ui-dialog modal ${className}`} {...props}
      onOpenAutoFocus={event => { playGlide(440, 587, 140, 0.02); onOpenAutoFocus?.(event) }} data-lenis-prevent>
      {children}
      {showCloseButton && <DialogPrimitive.Close className="icon-button ui-close" aria-label="Tutup panel"><X /></DialogPrimitive.Close>}
    </DialogPrimitive.Content>
  </DialogPrimitive.Portal>
}
