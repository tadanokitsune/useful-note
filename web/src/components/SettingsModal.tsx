import React, { useState } from 'react';
import type {
  ActiveTool,
  AppPreferences,
  EraserMode,
  FingerRole,
  HighlighterSettings,
  InputMode,
  PenSettings,
  PenType,
  StabilizationLevel,
  StrokeLineStyle,
} from '../types/models';
import { argbToHex, ERASER_META, hexToArgb, PEN_META, STAB_PRESETS } from '../types/models';

interface SettingsModalProps {
  initialTab: 'pen' | 'input';
  activeTool: ActiveTool;
  penSettings: PenSettings;
  highlighterSettings: HighlighterSettings;
  eraserMode: EraserMode;
  eraserRadiusPt: number;
  preferences: AppPreferences;
  onClose: () => void;
  onSelectPenType: (pt: PenType) => void;
  onChangePenSettings: (patch: Partial<PenSettings>) => void;
  onChangeHighlighterSettings: (patch: Partial<HighlighterSettings>) => void;
  onChangeEraserMode: (mode: EraserMode) => void;
  onChangeEraserRadius: (r: number) => void;
  onUpdatePreferences: (patch: Partial<AppPreferences>) => void;
  onSetStabilizationForPen: (pt: PenType, lvl: Exclude<StabilizationLevel, 'CUSTOM'>) => void;
  onToggleTailFlickForPen: (pt: PenType, enabled: boolean) => void;
  onSaveCurrentToSlot: (idx: number) => void;
  onSelectQuickSlot: (idx: number) => void;
}

const PEN_TYPES: PenType[] = ['FOUNTAIN', 'BALLPOINT', 'BRUSH', 'PENCIL', 'HIGHLIGHTER'];

const FINGER_ROLES: { id: FingerRole; label: string; desc: string }[] = [
  { id: 'SCROLL_ONLY', label: 'スクロール専用', desc: '指1本で画面移動（誤筆記を完全防止）' },
  { id: 'SCROLL_AND_LONG_PRESS_TEXT', label: 'スクロール＋長押しPDF選択', desc: '指で移動、長押しでPDFテキスト操作' },
  { id: 'LASSO_SELECT', label: '指で投げ縄選択', desc: 'ペンで書きつつ指1本で即投げ縄' },
  { id: 'DRAW', label: '指でも筆記する', desc: 'ペンと指のどちらでもそのまま筆記' },
];

export const SettingsModal: React.FC<SettingsModalProps> = ({
  initialTab,
  activeTool,
  penSettings,
  highlighterSettings,
  eraserMode,
  eraserRadiusPt,
  preferences,
  onClose,
  onSelectPenType,
  onChangePenSettings,
  onChangeHighlighterSettings,
  onChangeEraserMode,
  onChangeEraserRadius,
  onUpdatePreferences,
  onSetStabilizationForPen,
  onToggleTailFlickForPen,
  onSaveCurrentToSlot,
  onSelectQuickSlot,
}) => {
  const [tab, setTab] = useState<'pen' | 'input'>(initialTab);
  const currentPenType: PenType = activeTool === 'HIGHLIGHTER' ? 'HIGHLIGHTER' : penSettings.penType;
  const [stabEditPen, setStabEditPen] = useState<PenType>(currentPenType);

  const isHl = activeTool === 'HIGHLIGHTER';
  const curColor = isHl ? highlighterSettings.colorArgb : penSettings.colorArgb;
  const curWidth = isHl ? highlighterSettings.widthPt : penSettings.widthPt;
  const curAlpha = isHl ? highlighterSettings.alpha : penSettings.alpha;
  const meta = PEN_META[currentPenType];
  const barCfg = preferences.penBarConfigs[currentPenType];
  const stab = preferences.penStabilizations?.[stabEditPen] ?? preferences.stabilization;

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <div className="tabs">
          <button className={`tab-btn ${tab === 'pen' ? 'active' : ''}`} onClick={() => setTab('pen')}>
            ペン・色
          </button>
          <button className={`tab-btn ${tab === 'input' ? 'active' : ''}`} onClick={() => setTab('input')}>
            手ブレ補正・入力
          </button>
        </div>

        <div className="modal-body">
          {tab === 'pen' ? (
            activeTool === 'ERASER' ? (
              <>
                <div className="form-row">
                  <label>消しゴムの種類</label>
                  <div className="chip-row">
                    {(Object.keys(ERASER_META) as EraserMode[]).map((m) => (
                      <button
                        key={m}
                        className={`chip ${eraserMode === m ? 'active' : ''}`}
                        onClick={() => onChangeEraserMode(m)}
                      >
                        {ERASER_META[m].labelJa}
                      </button>
                    ))}
                  </div>
                  <small className="muted">{ERASER_META[eraserMode].descJa}</small>
                </div>
                <div className="form-row">
                  <label>消しゴムサイズ（ズーム連動）: {Math.round(eraserRadiusPt)} pt</label>
                  <input
                    type="range"
                    min={5}
                    max={36}
                    value={eraserRadiusPt}
                    onChange={(e) => onChangeEraserRadius(parseFloat(e.target.value))}
                  />
                </div>
              </>
            ) : (
              <>
                <div className="form-row">
                  <label>ペンの種類</label>
                  <div className="chip-row">
                    {PEN_TYPES.map((pt) => (
                      <button
                        key={pt}
                        className={`chip ${currentPenType === pt ? 'active' : ''}`}
                        onClick={() => onSelectPenType(pt)}
                      >
                        {PEN_META[pt].labelJa}
                      </button>
                    ))}
                  </div>
                </div>

                {barCfg && (
                  <div className="form-row">
                    <div className="row-between">
                      <label>保存プリセット（太さ・色・線種）</label>
                      <button
                        className="btn-secondary small"
                        onClick={() => onSaveCurrentToSlot(barCfg.selectedWidthIndex ?? 1)}
                      >
                        スロット{(barCfg.selectedWidthIndex ?? 1) + 1}に保存
                      </button>
                    </div>
                    <div className="chip-row">
                      {barCfg.widthPresets.slice(0, 3).map((w, idx) => {
                        const col = barCfg.presetColors?.[idx];
                        const st = isHl ? 'SOLID' : barCfg.presetLineStyles?.[idx] || 'SOLID';
                        const mark = st === 'DASHED' ? '╌' : st === 'DOTTED' ? '⋯' : '━';
                        return (
                          <button
                            key={idx}
                            className={`chip ${idx === barCfg.selectedWidthIndex ? 'active' : ''}`}
                            onClick={() => onSelectQuickSlot(idx)}
                          >
                            {col != null && (
                              <span
                                className="inline-dot"
                                style={{ background: argbToHex(col) }}
                              />
                            )}
                            {idx + 1}: {w.toFixed(1)}pt {mark}
                          </button>
                        );
                      })}
                    </div>
                  </div>
                )}

                {!isHl && (
                  <div className="form-row">
                    <label>線の種類</label>
                    <div className="chip-row">
                      {(['SOLID', 'DASHED', 'DOTTED'] as StrokeLineStyle[]).map((st) => (
                        <button
                          key={st}
                          className={`chip ${penSettings.lineStyle === st ? 'active' : ''}`}
                          onClick={() => onChangePenSettings({ lineStyle: st })}
                        >
                          {st === 'SOLID' ? '━━ 実線' : st === 'DASHED' ? '━ ━ 破線' : '・・・ 点線'}
                        </button>
                      ))}
                    </div>
                  </div>
                )}

                <div className="form-row">
                  <label>太さ: {curWidth.toFixed(1)} pt</label>
                  <input
                    type="range"
                    min={meta.minW}
                    max={meta.maxW}
                    step={0.1}
                    value={curWidth}
                    onChange={(e) => {
                      const v = parseFloat(e.target.value);
                      if (isHl) onChangeHighlighterSettings({ widthPt: v });
                      else onChangePenSettings({ widthPt: v });
                    }}
                  />
                </div>

                <div className="form-row">
                  <label>不透明度: {Math.round(curAlpha * 100)}%</label>
                  <input
                    type="range"
                    min={isHl ? 0.15 : 0.25}
                    max={isHl ? 0.65 : 1.0}
                    step={0.01}
                    value={curAlpha}
                    onChange={(e) => {
                      const v = parseFloat(e.target.value);
                      if (isHl) onChangeHighlighterSettings({ alpha: v });
                      else onChangePenSettings({ alpha: v });
                    }}
                  />
                </div>

                {isHl && (
                  <label className="switch-row">
                    <span>
                      <strong>蛍光マーカー直線ロック</strong>
                      <small className="muted block">長押しなしでまっすぐ引けます</small>
                    </span>
                    <input
                      type="checkbox"
                      checked={highlighterSettings.straightLineMode}
                      onChange={(e) => onChangeHighlighterSettings({ straightLineMode: e.target.checked })}
                    />
                  </label>
                )}

                <div className="form-row">
                  <label>カラー</label>
                  <div className="row-gap">
                    <input
                      type="color"
                      value={argbToHex(curColor)}
                      onChange={(e) => {
                        const c = hexToArgb(e.target.value);
                        if (isHl) onChangeHighlighterSettings({ colorArgb: c });
                        else onChangePenSettings({ colorArgb: c });
                      }}
                      style={{ width: 44, height: 34, border: 'none', cursor: 'pointer' }}
                    />
                    <span className="muted">{argbToHex(curColor)}</span>
                  </div>
                </div>
              </>
            )
          ) : (
            <>
              <div className="form-row">
                <label>入力デバイス最適化</label>
                <div className="chip-row">
                  {(
                    [
                      ['AUTO', '自動判定'],
                      ['FINGER', '指モード'],
                      ['STYLUS', 'タッチペン'],
                    ] as [InputMode, string][]
                  ).map(([m, label]) => (
                    <button
                      key={m}
                      className={`chip ${preferences.inputMode === m ? 'active' : ''}`}
                      onClick={() => onUpdatePreferences({ inputMode: m })}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>

              <div className="form-row">
                <label>ペンごとの手ブレ補正設定（個別保存）</label>
                <div className="chip-row">
                  {PEN_TYPES.map((pt) => {
                    const s = preferences.penStabilizations?.[pt] ?? preferences.stabilization;
                    return (
                      <button
                        key={pt}
                        className={`chip ${stabEditPen === pt ? 'active' : ''}`}
                        onClick={() => setStabEditPen(pt)}
                      >
                        {PEN_META[pt].labelJa}({s.level})
                      </button>
                    );
                  })}
                </div>
              </div>

              <div className="form-row">
                <label>{PEN_META[stabEditPen].labelJa} の手ブレ補正レベル</label>
                <div className="chip-row">
                  {(['OFF', 'LOW', 'MEDIUM', 'HIGH', 'MAX'] as const).map((lvl) => (
                    <button
                      key={lvl}
                      className={`chip ${stab.level === lvl ? 'active' : ''}`}
                      onClick={() => onSetStabilizationForPen(stabEditPen, lvl)}
                    >
                      {STAB_PRESETS[lvl].labelJa}
                    </button>
                  ))}
                </div>
              </div>

              <label className="switch-row">
                <span>
                  <strong>はね・抜き異常補正（{PEN_META[stabEditPen].labelJa}）</strong>
                  <small className="muted block">指を離すときの長い「はね」を自動修正</small>
                </span>
                <input
                  type="checkbox"
                  checked={stab.tailFlickCorrection}
                  onChange={(e) => onToggleTailFlickForPen(stabEditPen, e.target.checked)}
                />
              </label>

              <label className="switch-row">
                <span>
                  <strong>図形・数式曲線 自動補正（長押し）</strong>
                  <small className="muted block">直線・矢印・三角・四角・円・放物線・x³・sin・cos</small>
                </span>
                <input
                  type="checkbox"
                  checked={preferences.holdToSnapEnabled}
                  onChange={(e) => onUpdatePreferences({ holdToSnapEnabled: e.target.checked })}
                />
              </label>

              <label className="switch-row">
                <span>
                  <strong>閉じた図形を自動で半透明塗りつぶし</strong>
                  <small className="muted block">円・楕円・三角・四角を長押し補正時に自動塗りつぶし</small>
                </span>
                <input
                  type="checkbox"
                  checked={preferences.autoFillClosedShapes}
                  onChange={(e) => onUpdatePreferences({ autoFillClosedShapes: e.target.checked })}
                />
              </label>

              <label className="switch-row">
                <span>
                  <strong>ズームロック（横幅フィット固定）</strong>
                  <small className="muted block">筆記中の左右ズレ・拡大縮小を防止し縦スクロールのみに制限</small>
                </span>
                <input
                  type="checkbox"
                  checked={preferences.zoomLockEnabled}
                  onChange={(e) => onUpdatePreferences({ zoomLockEnabled: e.target.checked })}
                />
              </label>

              <div className="form-row">
                <label>パームリジェクション時の「指1本」の役割</label>
                <div className="chip-row">
                  {FINGER_ROLES.map((r) => (
                    <button
                      key={r.id}
                      className={`chip ${preferences.fingerRole === r.id ? 'active' : ''}`}
                      onClick={() => onUpdatePreferences({ fingerRole: r.id })}
                    >
                      {r.label}
                    </button>
                  ))}
                </div>
                <small className="muted">
                  {FINGER_ROLES.find((r) => r.id === preferences.fingerRole)?.desc}
                </small>
              </div>

              <label className="switch-row">
                <span>
                  <strong>親指操作モード（下部ツールバー）</strong>
                  <small className="muted block">ツールバーを画面下部に配置して片手で押しやすくします</small>
                </span>
                <input
                  type="checkbox"
                  checked={preferences.bottomToolbarMode}
                  onChange={(e) => onUpdatePreferences({ bottomToolbarMode: e.target.checked })}
                />
              </label>

              <div className="form-row">
                <label>ツールバーの並び順</label>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
                  {(preferences.toolOrder?.length
                    ? preferences.toolOrder
                    : (['PEN', 'HIGHLIGHTER', 'ERASER', 'LASSO', 'TEXT', 'TAPE', 'LASER', 'HAND'] as ActiveTool[])
                  ).map((tool, idx, arr) => {
                    const labels: Record<ActiveTool, string> = {
                      PEN: 'ペン',
                      HIGHLIGHTER: 'マーカー',
                      ERASER: '消しゴム',
                      LASSO: '投げ縄',
                      TEXT: 'テキスト',
                      TAPE: '暗記テープ',
                      LASER: 'レーザー',
                      HAND: '移動',
                    };
                    const move = (dir: -1 | 1) => {
                      const next = [...arr];
                      const target = idx + dir;
                      if (target < 0 || target >= next.length) return;
                      [next[idx], next[target]] = [next[target], next[idx]];
                      onUpdatePreferences({ toolOrder: next });
                    };
                    return (
                      <div key={tool} className="row-between" style={{ padding: '4px 8px', background: 'var(--bg)', borderRadius: 8 }}>
                        <span style={{ fontSize: 13, fontWeight: 600 }}>{labels[tool] || tool}</span>
                        <div className="row-gap">
                          <button className="btn-secondary small" disabled={idx === 0} onClick={() => move(-1)}>
                            ▲
                          </button>
                          <button className="btn-secondary small" disabled={idx === arr.length - 1} onClick={() => move(1)}>
                            ▼
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>

              <div className="form-row">
                <label>表示・OCR 言語 / Language</label>
                <div className="chip-row">
                  {(
                    [
                      ['SYSTEM', '自動 / Auto'],
                      ['JA', '日本語'],
                      ['EN', 'English'],
                      ['ZH_CN', '简体中文'],
                      ['ZH_TW', '繁體中文'],
                      ['KO', '한국어'],
                      ['ES', 'Español'],
                      ['FR', 'Français'],
                      ['DE', 'Deutsch'],
                    ] as const
                  ).map(([code, label]) => (
                    <button
                      key={code}
                      className={`chip ${(preferences.appLanguage || 'SYSTEM') === code ? 'active' : ''}`}
                      onClick={() => onUpdatePreferences({ appLanguage: code })}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>

              <label className="switch-row">
                <span>
                  <strong>ダークモード</strong>
                </span>
                <input
                  type="checkbox"
                  checked={preferences.darkMode}
                  onChange={(e) => onUpdatePreferences({ darkMode: e.target.checked })}
                />
              </label>
            </>
          )}
        </div>

        <div className="modal-actions">
          <button className="btn-primary" onClick={onClose}>
            閉じる
          </button>
        </div>
      </div>
    </div>
  );
};
