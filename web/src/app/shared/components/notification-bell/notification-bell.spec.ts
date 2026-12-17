import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { NotificationBellComponent } from './notification-bell';
import { LocalStorageService } from '../../services/local-storage-service';
import { NOTIFICATIONS_BASE_URL } from '../../api/notifications';

describe('NotificationBellComponent', () => {
  let component: NotificationBellComponent;
  let fixture: ComponentFixture<NotificationBellComponent>;
  let httpMock: HttpTestingController;
  let localStorageSpy: jasmine.SpyObj<LocalStorageService>;

  beforeEach(async () => {
    localStorageSpy = jasmine.createSpyObj('LocalStorageService', ['getItem', 'setItem', 'removeItem']);
    localStorageSpy.getItem.and.callFake((key: string) => (key === 'access_token' ? 'fake-jwt' : null));

    await TestBed.configureTestingModule({
      imports: [NotificationBellComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: LocalStorageService, useValue: localStorageSpy },
      ],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(NotificationBellComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();

    const req = httpMock.expectOne((r) => r.url === NOTIFICATIONS_BASE_URL && r.method === 'GET');
    req.flush({
      success: true,
      message: 'OK',
      response: 200,
      data: {
        notifications: [
          {
            id: 'notif-1',
            scope: 'USER',
            type: 'ACCOUNT_SETUP_COMPLETED',
            title: 'Welcome to MERRA',
            message: 'Your account setup is complete.',
            read: false,
            createdAt: new Date().toISOString(),
          },
        ],
        unreadCount: 1,
        totalElements: 1,
        page: 0,
        size: 20,
      },
    });
    fixture.detectChanges();
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('should render unread count and allow marking notification as read', () => {
    expect(component.unreadCount()).toBe(1);
    expect(component.badgeLabel()).toBe('1');

    component.markRead(component.notifications()[0]);
    const patchReq = httpMock.expectOne(`${NOTIFICATIONS_BASE_URL}/notif-1/read`);
    expect(patchReq.request.method).toBe('PATCH');
    patchReq.flush({
      success: true,
      message: 'Read',
      response: 200,
      data: {
        ...component.notifications()[0],
        read: true,
      },
    });

    expect(component.unreadCount()).toBe(0);
    expect(component.notifications()[0].read).toBeTrue();
  });
});
