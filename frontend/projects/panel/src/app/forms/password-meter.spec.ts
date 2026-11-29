import { TestBed } from '@angular/core/testing';
import { PasswordMeter, passwordStrength } from './password-meter';

describe('passwordStrength', () => {
  it('lights nothing for an empty password and one bar while the length rule fails', () => {
    expect(passwordStrength('')).toBe(0);
    expect(passwordStrength('corta')).toBe(1);
    expect(passwordStrength('x'.repeat(65))).toBe(1);
  });

  it('lights two bars once the length rule passes, more with length and variety', () => {
    expect(passwordStrength('tiendacasa')).toBe(2);
    expect(passwordStrength('tiendacasanativa')).toBe(3);
    expect(passwordStrength('Tienda-Casa-2026')).toBe(4);
  });
});

describe('PasswordMeter', () => {
  it('marks the length rule as met and carries the hint id', async () => {
    const fixture = TestBed.createComponent(PasswordMeter);
    fixture.componentRef.setInput('hintId', 'new-password-hint');
    fixture.componentRef.setInput('value', 'corta');
    await fixture.whenStable();
    const rule = (): HTMLElement => fixture.nativeElement.querySelector('#new-password-hint li');
    expect(rule().classList.contains('is-ok')).toBe(false);

    fixture.componentRef.setInput('value', 'una-contrasena-larga');
    await fixture.whenStable();
    expect(rule().classList.contains('is-ok')).toBe(true);
    expect(fixture.nativeElement.querySelectorAll('.rl-pw-meter span.is-on').length).toBe(3);
  });
});
