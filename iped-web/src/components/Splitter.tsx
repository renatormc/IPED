import { useCallback } from 'react'

interface Props {
  direction: 'horizontal' | 'vertical'
  /** Called while dragging with the pointer movement in pixels since the last call. */
  onResize: (delta: number) => void
}

/** A draggable bar between two panes. */
export function Splitter({ direction, onResize }: Props) {
  const onPointerDown = useCallback(
    (e: React.PointerEvent) => {
      e.preventDefault()
      let last = direction === 'horizontal' ? e.clientX : e.clientY
      const move = (ev: PointerEvent) => {
        const pos = direction === 'horizontal' ? ev.clientX : ev.clientY
        onResize(pos - last)
        last = pos
      }
      const up = () => {
        window.removeEventListener('pointermove', move)
        window.removeEventListener('pointerup', up)
        document.body.classList.remove('resizing')
      }
      document.body.classList.add('resizing')
      window.addEventListener('pointermove', move)
      window.addEventListener('pointerup', up)
    },
    [direction, onResize],
  )
  return <div className={`splitter splitter-${direction}`} onPointerDown={onPointerDown} />
}
