import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api, toApiError } from '../core/api';
import { Auth } from '../core/auth';
import { LabelPipe, WhenPipe } from '../core/format';
import { PASSWORD_PATTERN } from './auth-pages';

@Component({
  selector: 'app-profile',
  imports: [FormsModule, LabelPipe, WhenPipe],
  templateUrl: './profile.html',
})
export class ProfilePage {
  private api = inject(Api);
  auth = inject(Auth);
  readonly passwordPattern = PASSWORD_PATTERN;

  fullName = this.auth.user()?.fullName ?? '';
  nameBusy = signal(false);
  nameMessage = signal('');
  nameError = signal('');

  current = '';
  next = '';
  confirm = '';
  pwBusy = signal(false);
  pwMessage = signal('');
  pwError = signal('');

  async saveName() {
    this.nameBusy.set(true);
    this.nameMessage.set('');
    this.nameError.set('');
    try {
      this.auth.user.set(await this.api.updateProfile(this.fullName.trim()));
      this.nameMessage.set('Profile updated.');
    } catch (e) {
      this.nameError.set(toApiError(e).message);
    } finally {
      this.nameBusy.set(false);
    }
  }

  async changePassword() {
    this.pwMessage.set('');
    this.pwError.set('');
    if (this.next !== this.confirm) {
      this.pwError.set('The new passwords do not match.');
      return;
    }
    this.pwBusy.set(true);
    try {
      await this.api.changePassword(this.current, this.next);
      this.current = this.next = this.confirm = '';
      this.pwMessage.set('Password changed.');
    } catch (e) {
      const err = toApiError(e);
      this.pwError.set(err.fields['newPassword'] ?? err.message);
    } finally {
      this.pwBusy.set(false);
    }
  }
}
