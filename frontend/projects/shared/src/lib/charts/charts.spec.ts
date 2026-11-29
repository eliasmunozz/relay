import { ComponentFixture, TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { RlBarList } from './bar-list';
import { labelStep } from './chart-math';
import { RlColumnChart } from './column-chart';
import { RlSplitBar } from './split-bar';

function textsOf(elements: Iterable<Element>): string[] {
  return Array.from(elements, (element) => (element.textContent ?? '').replace(/\s+/g, ' ').trim());
}

describe('shared charts', () => {
  describe('rl-bar-list', () => {
    let fixture: ComponentFixture<RlBarList>;
    let element: HTMLElement;

    function render(items: { label: string; value: number }[], total: number | null = null): void {
      fixture = TestBed.createComponent(RlBarList);
      element = fixture.nativeElement as HTMLElement;
      fixture.componentRef.setInput('items', items);
      fixture.componentRef.setInput('total', total);
      fixture.detectChanges();
    }

    it('sizes each bar against the largest value and keeps a visible sliver for small ones', () => {
      render([
        { label: 'Precio', value: 10 },
        { label: 'Envío', value: 5 },
        { label: 'Otros', value: 0 },
      ]);

      const fills = Array.from(element.querySelectorAll<HTMLElement>('.rl-bar-fill'));
      expect(fills.map((fill) => fill.style.width)).toEqual(['100%', '50%', '0%']);
      expect(fills.map((fill) => fill.style.minWidth)).toEqual(['2px', '2px', '0px']);
    });

    it('shows the percentage of the total when one is given', () => {
      render(
        [
          { label: 'Precio', value: 10 },
          { label: 'Envío', value: 5 },
          { label: 'Otros', value: 5 },
        ],
        20,
      );

      expect(textsOf(element.querySelectorAll('.rl-bar-share'))).toEqual(['50%', '25%', '25%']);
      expect(textsOf(element.querySelectorAll('.rl-bar-value'))).toEqual(['10', '5', '5']);
    });

    it('leaves the share out without a total, and gives the full label as title', () => {
      render([{ label: 'Cambio de talla y color', value: 3 }]);

      expect(textsOf(element.querySelectorAll('.rl-bar-share'))).toEqual(['']);
      expect(element.querySelector('.rl-bar-label')?.getAttribute('title')).toBe(
        'Cambio de talla y color',
      );
    });

    it('says there is no data when the list is empty', () => {
      render([]);

      expect(element.querySelector('ul')).toBeNull();
      expect(element.textContent).toContain('Sin datos en este periodo.');
    });
  });

  describe('rl-column-chart', () => {
    let fixture: ComponentFixture<RlColumnChart>;
    let element: HTMLElement;

    function render(items: { label: string; value: number }[]): void {
      fixture = TestBed.createComponent(RlColumnChart);
      element = fixture.nativeElement as HTMLElement;
      fixture.componentRef.setInput('items', items);
      fixture.detectChanges();
    }

    function weeks(count: number): { label: string; value: number }[] {
      return Array.from({ length: count }, (_, index) => ({
        label: `D${index + 1}`,
        value: index,
      }));
    }

    it('names each column with its label and value', () => {
      render([
        { label: '6 oct', value: 12 },
        { label: '13 oct', value: 0 },
      ]);

      const hits = Array.from(element.querySelectorAll('.rl-column-hit'));
      expect(hits.map((hit) => hit.getAttribute('aria-label'))).toEqual([
        '6 oct: 12 conversaciones',
        '13 oct: 0 conversaciones',
      ]);
      expect(hits.every((hit) => hit.getAttribute('tabindex') === '0')).toBe(true);
    });

    it('scales the columns to the largest value and draws a zero column with no height', () => {
      render([
        { label: '6 oct', value: 12 },
        { label: '13 oct', value: 6 },
        { label: '20 oct', value: 0 },
      ]);

      const bars = Array.from(element.querySelectorAll<HTMLElement>('.rl-column-bar'));
      expect(bars.map((bar) => bar.style.height)).toEqual(['100%', '50%', '0%']);
      expect(bars[2].style.minHeight).toBe('0px');
    });

    it('writes every x label up to eight columns', () => {
      render(weeks(8));

      const labels = textsOf(element.querySelectorAll('.rl-column-labels li')).filter(Boolean);
      expect(labels).toHaveLength(8);
    });

    it('writes only every Nth x label past eight columns', () => {
      render(weeks(10));

      const labels = textsOf(element.querySelectorAll('.rl-column-labels li')).filter(Boolean);
      expect(labels).toEqual(['D1', 'D3', 'D5', 'D7', 'D9']);
      expect(element.querySelectorAll('.rl-column-labels li')).toHaveLength(10);
    });

    it('computes the label step from the count', () => {
      expect([labelStep(1), labelStep(8), labelStep(9), labelStep(17), labelStep(18)]).toEqual([
        1, 1, 2, 3, 3,
      ]);
    });

    it('keeps a data table for screen readers with the same values', () => {
      render([
        { label: '6 oct', value: 12 },
        { label: '13 oct', value: 0 },
      ]);

      const rows = Array.from(element.querySelectorAll('table tbody tr'), (row) =>
        textsOf(row.querySelectorAll('th, td')),
      );
      expect(rows).toEqual([
        ['6 oct', '12'],
        ['13 oct', '0'],
      ]);
    });
  });

  describe('rl-split-bar', () => {
    let fixture: ComponentFixture<RlSplitBar>;
    let element: HTMLElement;

    function render(
      segments: { label: string; value: number; tone: 'positive' | 'neutral' | 'negative' }[],
    ): void {
      fixture = TestBed.createComponent(RlSplitBar);
      element = fixture.nativeElement as HTMLElement;
      fixture.componentRef.setInput('segments', segments);
      fixture.detectChanges();
    }

    it('leaves zero segments out of the bar but keeps them in the legend', () => {
      render([
        { label: 'Positivo', value: 12, tone: 'positive' },
        { label: 'Neutral', value: 0, tone: 'neutral' },
        { label: 'Negativo', value: 18, tone: 'negative' },
      ]);

      const parts = Array.from(element.querySelectorAll<HTMLElement>('.rl-split-part'));
      expect(parts.map((part) => part.dataset['tone'])).toEqual(['positive', 'negative']);
      expect(parts.map((part) => part.style.flexGrow)).toEqual(['12', '18']);
      expect(textsOf(element.querySelectorAll('.rl-split-item'))).toEqual([
        'Positivo 12 · 40%',
        'Neutral 0 · 0%',
        'Negativo 18 · 60%',
      ]);
    });

    it('says there is no data and shows zero shares when the total is zero', () => {
      render([
        { label: 'Positivo', value: 0, tone: 'positive' },
        { label: 'Negativo', value: 0, tone: 'negative' },
      ]);

      expect(element.querySelector('.rl-split-bar')).toBeNull();
      expect(element.textContent).toContain('Sin datos en este periodo.');
      expect(textsOf(element.querySelectorAll('.rl-split-item'))).toEqual([
        'Positivo 0 · 0%',
        'Negativo 0 · 0%',
      ]);
    });
  });
});
