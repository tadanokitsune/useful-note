import React, { useEffect, useState } from 'react';
import { Play, Pause, RotateCcw, X } from 'lucide-react';

interface StudyTimerProps {
  onClose: () => void;
}

export const StudyTimer: React.FC<StudyTimerProps> = ({ onClose }) => {
  const [mode, setMode] = useState<'pomodoro' | 'stopwatch'>('pomodoro');
  const [running, setRunning] = useState(false);
  const [seconds, setSeconds] = useState(25 * 60);

  useEffect(() => {
    if (!running) return;
    const id = window.setInterval(() => {
      setSeconds((s) => {
        if (mode === 'pomodoro') {
          if (s <= 1) {
            setRunning(false);
            return 0;
          }
          return s - 1;
        }
        return s + 1;
      });
    }, 1000);
    return () => window.clearInterval(id);
  }, [running, mode]);

  const switchMode = (next: 'pomodoro' | 'stopwatch') => {
    setRunning(false);
    setMode(next);
    setSeconds(next === 'pomodoro' ? 25 * 60 : 0);
  };

  const mm = String(Math.floor(seconds / 60)).padStart(2, '0');
  const ss = String(seconds % 60).padStart(2, '0');

  return (
    <div
      style={{
        position: 'absolute',
        top: 12,
        right: 12,
        zIndex: 28,
        background: 'var(--surface)',
        border: '1px solid var(--border)',
        borderRadius: 14,
        padding: '8px 12px',
        boxShadow: 'var(--shadow)',
        display: 'flex',
        flexDirection: 'column',
        gap: 6,
        minWidth: 180,
      }}
    >
      <div className="row-between">
        <div className="row-gap">
          <button
            className={`chip ${mode === 'pomodoro' ? 'active' : ''}`}
            style={{ padding: '2px 7px', fontSize: 11 }}
            onClick={() => switchMode('pomodoro')}
          >
            25分
          </button>
          <button
            className={`chip ${mode === 'stopwatch' ? 'active' : ''}`}
            style={{ padding: '2px 7px', fontSize: 11 }}
            onClick={() => switchMode('stopwatch')}
          >
            計測
          </button>
        </div>
        <button className="icon-btn" style={{ width: 22, height: 22 }} onClick={onClose}>
          <X size={14} />
        </button>
      </div>
      <div className="row-between">
        <strong style={{ fontSize: 22, fontVariantNumeric: 'tabular-nums' }}>
          {mm}:{ss}
        </strong>
        <div className="row-gap">
          <button className="icon-btn active" onClick={() => setRunning((r) => !r)}>
            {running ? <Pause size={15} /> : <Play size={15} />}
          </button>
          <button
            className="icon-btn"
            onClick={() => {
              setRunning(false);
              setSeconds(mode === 'pomodoro' ? 25 * 60 : 0);
            }}
          >
            <RotateCcw size={14} />
          </button>
        </div>
      </div>
    </div>
  );
};
