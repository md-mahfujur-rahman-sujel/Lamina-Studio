import React from 'react';
import { Play } from 'lucide-react';
import { computeSpringMetrics, MotionConfig } from '../engine/themeEngine';

interface MotionPhysicsPanelProps {
  motion: MotionConfig;
  onChange: (next: MotionConfig) => void;
  onTriggerMotion: () => void;
}

export const MotionPhysicsPanel: React.FC<MotionPhysicsPanelProps> = ({
  motion,
  onChange,
  onTriggerMotion,
}) => {
  const spring = computeSpringMetrics(
    motion.stiffness,
    motion.damping,
    motion.speedScale
  );

  // Generate SVG polyline points for damped harmonic oscillator preview
  const points: string[] = [];
  const width = 320;
  const height = 96;
  const baselineY = 74;
  const targetY = 26;
  const omega = Math.sqrt(motion.stiffness);
  const zeta = spring.dampingRatio;

  for (let i = 0; i <= 60; i++) {
    const t = (i / 60) * 0.9;
    const x = (i / 60) * width;
    let displacement = 0;
    if (zeta < 1) {
      const wd = omega * Math.sqrt(1 - zeta * zeta);
      displacement =
        1 -
        Math.exp(-zeta * omega * t) *
          (Math.cos(wd * t) +
            (zeta / Math.sqrt(1 - zeta * zeta)) * Math.sin(wd * t));
    } else {
      displacement = 1 - Math.exp(-omega * t) * (1 + omega * t);
    }
    const y = baselineY - displacement * (baselineY - targetY);
    points.push(`${x.toFixed(1)},${y.toFixed(1)}`);
  }

  return (
    <div className="space-y-6">
      <div className="flex items-start justify-between gap-4">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">
            System-Wide Animation &amp; Spring Physics
          </h2>
          <p className="text-sm text-slate-600 mt-1">
            Replace Android&apos;s stock linear interpolators inside{' '}
            <code className="font-mono text-xs text-slate-800">
              WindowManager
            </code>{' '}
            with natural Cupertino spring curves.
          </p>
        </div>

        <button
          type="button"
          onClick={onTriggerMotion}
          className="inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-medium text-white bg-[#007AFF] rounded-lg hover:bg-[#0066D6] transition-colors whitespace-nowrap shrink-0 cursor-pointer"
        >
          <Play className="w-3.5 h-3.5" />
          Play Preview
        </button>
      </div>

      {/* Curve Telemetry Grid */}
      <div className="grid grid-cols-3 gap-4 py-3 border-y border-slate-200">
        <div>
          <div className="text-xs text-slate-500">Settling Duration</div>
          <div className="text-xl font-semibold text-slate-900 font-mono tabular-nums mt-0.5">
            {motion.reducedMotion ? 'Reduced' : `${spring.estimatedDurationMs}ms`}
          </div>
        </div>
        <div>
          <div className="text-xs text-slate-500">Damping Ratio (ζ)</div>
          <div className="text-xl font-semibold text-slate-900 font-mono tabular-nums mt-0.5">
            {spring.dampingRatio.toFixed(3)}
          </div>
        </div>
        <div>
          <div className="text-xs text-slate-500">Spring Overshoot</div>
          <div className="text-xl font-semibold text-slate-900 font-mono tabular-nums mt-0.5">
            {motion.reducedMotion ? '0%' : `${spring.overshootPercent}%`}
          </div>
        </div>
      </div>

      {/* Spring Response Curve Plot */}
      <div className="p-4 rounded-xl border border-slate-200 bg-slate-50">
        <div className="flex items-center justify-between text-xs text-slate-500 mb-2">
          <span>
            {motion.reducedMotion
              ? 'Reduced Motion Active (Crossfade Fallback)'
              : 'Damped Spring Response'}
          </span>
          <span className="font-mono text-[11px]">
            {motion.reducedMotion ? 'ease-out (120ms)' : spring.cssCubicBezier}
          </span>
        </div>
        <svg
          viewBox={`0 0 ${width} ${height}`}
          className="w-full h-24 overflow-visible"
          role="img"
          aria-label="Spring response curve graph"
        >
          <line
            x1={0}
            y1={targetY}
            x2={width}
            y2={targetY}
            stroke="#CBD5E1"
            strokeDasharray="4 4"
            strokeWidth={1}
          />
          <polyline
            fill="none"
            stroke={motion.reducedMotion ? '#94A3B8' : '#007AFF'}
            strokeWidth={2.5}
            strokeLinecap="round"
            strokeLinejoin="round"
            points={points.join(' ')}
          />
        </svg>
      </div>

      {/* Sliders */}
      <div className="space-y-4">
        <div>
          <div className="flex items-center justify-between mb-1.5">
            <label
              htmlFor="spring-stiffness-range"
              className="text-xs font-medium text-slate-700"
            >
              Spring Stiffness (Tension)
            </label>
            <span className="font-mono text-xs text-slate-700 tabular-nums">
              {motion.stiffness} N/m
            </span>
          </div>
          <input
            id="spring-stiffness-range"
            type="range"
            min={180}
            max={520}
            step={10}
            value={motion.stiffness}
            onChange={(e) =>
              onChange({ ...motion, stiffness: Number(e.target.value) })
            }
            className="w-full accent-[#007AFF] cursor-pointer"
          />
        </div>

        <div>
          <div className="flex items-center justify-between mb-1.5">
            <label
              htmlFor="spring-damping-range"
              className="text-xs font-medium text-slate-700"
            >
              Friction / Damping
            </label>
            <span className="font-mono text-xs text-slate-700 tabular-nums">
              {motion.damping} Ns/m
            </span>
          </div>
          <input
            id="spring-damping-range"
            type="range"
            min={16}
            max={44}
            step={1}
            value={motion.damping}
            onChange={(e) =>
              onChange({ ...motion, damping: Number(e.target.value) })
            }
            className="w-full accent-[#007AFF] cursor-pointer"
          />
        </div>

        <div>
          <div className="flex items-center justify-between mb-1.5">
            <label
              htmlFor="speed-scale-range"
              className="text-xs font-medium text-slate-700"
            >
              WindowManager Playback Multiplier
            </label>
            <span className="font-mono text-xs text-slate-700 tabular-nums">
              {motion.speedScale.toFixed(2)}x
            </span>
          </div>
          <input
            id="speed-scale-range"
            type="range"
            min={0.5}
            max={1.6}
            step={0.05}
            value={motion.speedScale}
            onChange={(e) =>
              onChange({ ...motion, speedScale: Number(e.target.value) })
            }
            className="w-full accent-[#007AFF] cursor-pointer"
          />
        </div>
      </div>

      {/* Motion Feature Toggles */}
      <div className="space-y-4 pt-2 border-t border-slate-200">
        {(
          [
            {
              key: 'reducedMotion',
              title: 'Reduced Motion (Accessibility)',
              desc: 'Replaces spring bounces and capsule morphs with calm, fast crossfades.',
            },
            {
              key: 'dynamicIslandMorph',
              title: 'Dynamic Island Morph Transitions',
              desc: 'Smooth capsule expansion for media, timers, and system alerts.',
            },
            {
              key: 'predictiveBackCurve',
              title: 'iOS Edge-Swipe Back Gesture Curve',
              desc: 'Maps Android predictive back animations to horizontal sheet parallax.',
            },
            {
              key: 'windowScaleHook',
              title: 'Desktop Freeform Window Bounce',
              desc: 'Applies spring overshoot when minimizing or snapping tablet/desktop windows.',
            },
          ] as const
        ).map((item) => {
          const enabled = motion[item.key];
          return (
            <div
              key={item.key}
              className="flex items-center justify-between gap-4"
            >
              <div>
                <div className="text-sm font-medium text-slate-900">
                  {item.title}
                </div>
                <p className="text-xs text-slate-500 mt-0.5">{item.desc}</p>
              </div>
              <button
                type="button"
                role="switch"
                aria-checked={enabled}
                aria-label={item.title}
                onClick={() =>
                  onChange({ ...motion, [item.key]: !motion[item.key] })
                }
                className={`relative inline-flex h-6 w-11 shrink-0 rounded-full transition-colors cursor-pointer ${
                  enabled ? 'bg-[#007AFF]' : 'bg-slate-300'
                }`}
              >
                <span
                  className={`inline-block h-5 w-5 transform rounded-full bg-white shadow transition-transform mt-0.5 ${
                    enabled ? 'translate-x-5.5' : 'translate-x-0.5'
                  }`}
                />
              </button>
            </div>
          );
        })}
      </div>
    </div>
  );
};
