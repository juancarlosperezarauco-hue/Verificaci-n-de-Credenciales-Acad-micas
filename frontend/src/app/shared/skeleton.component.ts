import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
@Component({
 selector:'app-skeleton',changeDetection:ChangeDetectionStrategy.OnPush,
 template:`<div role="status" [attr.aria-label]="label()" aria-busy="true" class="skeleton">@for(row of placeholders();track $index){<div aria-hidden="true" class="skeleton-row"><span></span><span></span><span></span></div>}</div>`,
 styles:`:host{display:block}.skeleton{padding:12px 0;min-height:120px}.skeleton-row{display:grid;grid-template-columns:2fr 1fr 1fr;gap:16px;padding:19px 0;border-bottom:1px solid #f1f5f9}.skeleton-row span{height:18px;border-radius:5px;background:#e2e8f0;animation:pulse 1.5s ease-in-out infinite}@keyframes pulse{50%{opacity:.45}}@media(prefers-reduced-motion:reduce){.skeleton-row span{animation:none}}`,
})
export class SkeletonComponent {
 readonly rows=input(4);readonly label=input('Cargando datos');
 readonly placeholders=computed(()=>Array.from({length:Math.max(1,Math.min(10,Math.floor(this.rows())||1))}));
}
