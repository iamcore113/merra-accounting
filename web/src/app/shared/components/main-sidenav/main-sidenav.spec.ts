import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { of } from 'rxjs';

import { MainSidenav } from './main-sidenav';
import { AuthService } from '../../services/auth-service';

describe('MainSidenav', () => {
  let component: MainSidenav;
  let fixture: ComponentFixture<MainSidenav>;
  let authServiceSpy: jasmine.SpyObj<AuthService>;

  beforeEach(async () => {
    authServiceSpy = jasmine.createSpyObj('AuthService', ['logout']);
    authServiceSpy.logout.and.returnValue(of(void 0) as any);

    await TestBed.configureTestingModule({
      imports: [MainSidenav],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: authServiceSpy },
      ]
    })
    .compileComponents();

    fixture = TestBed.createComponent(MainSidenav);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should show floating logout confirmation bar and blurred backdrop on logout click', () => {
    expect(component.showLogoutConfirm).toBeFalse();
    expect(fixture.nativeElement.querySelector('.signout-floating-bar.visible')).toBeFalsy();
    expect(fixture.nativeElement.querySelector('.signout-backdrop.visible')).toBeFalsy();

    component.onLogout();
    fixture.detectChanges();

    expect(component.showLogoutConfirm).toBeTrue();
    expect(fixture.nativeElement.querySelector('.signout-floating-bar.visible')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('.signout-backdrop.visible')).toBeTruthy();
  });

  it('should hide floating logout confirmation bar when staying signed in', () => {
    component.onLogout();
    component.cancelLogout();

    expect(component.showLogoutConfirm).toBeFalse();
    expect(authServiceSpy.logout).not.toHaveBeenCalled();
  });

  it('should call authService.logout when confirming sign out', () => {
    component.onLogout();
    component.confirmLogout();

    expect(component.showLogoutConfirm).toBeFalse();
    expect(authServiceSpy.logout).toHaveBeenCalled();
  });
});
