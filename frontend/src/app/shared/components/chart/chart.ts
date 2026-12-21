import { ChangeDetectionStrategy, Component, ElementRef, OnDestroy, effect, inject, input, viewChild } from '@angular/core';

type Option = Record<string, unknown>;
interface ChartInstance { setOption(o: Option, notMerge?: boolean): void; resize(): void; dispose(): void; }

/**
 * Thin ECharts wrapper. ECharts is loaded on demand so it stays out of the main bundle, and rendered as SVG.
 * Always give it an aria-label and a text alternative (the table passed as content) because a chart alone is not accessible.
 */
@Component({
  selector: 'app-chart',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `<div #host role="img" [attr.aria-label]="label()" class="h-64 w-full"></div>`,
})
export class Chart implements OnDestroy {
  readonly option = input.required<Option>();
  readonly label = input.required<string>();
  private readonly host = viewChild.required<ElementRef<HTMLElement>>('host');
  private chart: ChartInstance | null = null;
  private observer: ResizeObserver | null = null;
  private destroyed = false;

  constructor() {
    effect(() => {
      const option = this.option();
      const el = this.host().nativeElement;
      void this.render(el, option);
    });
  }

  private async render(el: HTMLElement, option: Option): Promise<void> {
    if (!this.chart) {
      const [core, charts, components, renderers] = await Promise.all([
        import('echarts/core'), import('echarts/charts'), import('echarts/components'), import('echarts/renderers'),
      ]);
      if (this.destroyed) return;
      core.use([charts.BarChart, charts.LineChart, charts.PieChart, components.GridComponent, components.TooltipComponent, components.LegendComponent, renderers.SVGRenderer]);
      this.chart = core.init(el, undefined, { renderer: 'svg' }) as unknown as ChartInstance;
      if (typeof ResizeObserver !== 'undefined') { this.observer = new ResizeObserver(() => this.chart?.resize()); this.observer.observe(el); }
    }
    this.chart.setOption(option, true);
  }

  ngOnDestroy(): void { this.destroyed = true; this.observer?.disconnect(); this.chart?.dispose(); }
}
