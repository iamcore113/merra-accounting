import { Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';

@Component({
  selector: 'app-payment-terms-reminder',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './payment-terms-reminder.html',
  styleUrl: './payment-terms-reminder.scss',
})
export class PaymentTermsReminder {
  /** Compact variant for narrower containers such as contact forms and side drawers. */
  @Input() compact = false;
}
