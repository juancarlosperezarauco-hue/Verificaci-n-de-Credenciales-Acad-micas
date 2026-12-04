import { Component, ElementRef, OnInit, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink, ActivatedRoute } from '@angular/router';
import QRCode from 'qrcode';
import { finalize } from 'rxjs';
import { ApiService } from '../../core/api.service';
import { Credential } from '../../core/models';
import { OrganizationApi } from '../organization/organization.api';
import { DocumentTemplate, TemplatesApi } from '../templates/templates.api';
import { cycleError } from '../academic/academic.api';

import { FinishedCertificatesComponent } from '../activities/finished-certificates.component';
import { UiIconComponent } from '../../shared/ui-icon.component';

@Component({
  imports: [FormsModule, RouterLink, FinishedCertificatesComponent, UiIconComponent],
  templateUrl: './credentials.page.html',
})
export class CredentialsPage implements OnInit {
  private readonly api = inject(ApiService);
  readonly access = inject(OrganizationApi);
  readonly credentials = signal<Credential[]>([]);
  readonly activityFilter = signal(
    inject(ActivatedRoute).snapshot.queryParamMap.get('activity') ?? '',
  );
  scopedCredentials() {
    return this.credentials().filter(
      (c) => !this.activityFilter() || c.activityId === this.activityFilter(),
    );
  }
  search = '';
  statusFilter = 'ALL';
  readonly qrDialog = viewChild<ElementRef<HTMLDialogElement>>('qrDialog');
  visibleCredentials() {
    const term = this.search.trim().toLocaleLowerCase();
    return this.scopedCredentials().filter(
      (c) =>
        (this.statusFilter === 'ALL' || c.status === this.statusFilter) &&
        (!term ||
          (c.holderName + ' ' + c.title + ' ' + (c.verificationCode ?? ''))
            .toLocaleLowerCase()
            .includes(term)),
    );
  }
  count(status: string) {
    return this.scopedCredentials().filter((c) => c.status === status).length;
  }
  currentActivityName() {
    return (
      this.activityOptions().find((a) => a.id === this.activityFilter())?.name ??
      'Todos los certificados'
    );
  }
  closeQr() {
    this.qrDialog()?.nativeElement.close();
    this.qrData.set('');
  }
  activityOptions() {
    return [
      ...new Map(
        this.credentials()
          .filter((c) => c.activityId)
          .map((c) => [c.activityId!, { id: c.activityId!, name: c.activityName ?? 'Actividad' }]),
      ).values(),
    ];
  }
  readonly loading = signal(true);
  readonly error = signal('');
  readonly qrData = signal('');
  readonly generating = signal('');
  private readonly templateApi = inject(TemplatesApi);
  readonly templates = signal<DocumentTemplate[]>([]);
  ngOnInit(): void {
    this.reload();
    if (this.access.can('TEMPLATE_VIEW'))
      this.templateApi.list().subscribe({
        next: (r) => this.templates.set(r),
        error: (e) => this.error.set(cycleError(e)),
      });
  }

  revoke(item: Credential): void {
    const reason = window.prompt('Motivo de revocación:');
    if (!reason?.trim()) return;
    if (this.generating()) return;
    this.generating.set(item.id);
    this.api
      .revokeCredential(item.id, reason.trim())
      .pipe(finalize(() => this.generating.set('')))
      .subscribe({
        next: (updated) => this.replace(updated),
        error: (e) => this.error.set(cycleError(e)),
      });
  }

  async showQr(item: Credential): Promise<void> {
    this.qrData.set(
      await QRCode.toDataURL(`${window.location.origin}/verify/${item.verificationCode}`, {
        width: 320,
        margin: 1,
      }),
    );
    this.qrDialog()?.nativeElement.showModal();
  }

  reload(): void {
    this.loading.set(true);this.error.set('');
    this.api.listCredentials().subscribe({
      next: (items) => {
        this.credentials.set(items);
        this.loading.set(false);
      },
      error: (e) => {
        this.loading.set(false);
        this.error.set(cycleError(e));
      },
    });
  }

  replace(updated: Credential): void {
    this.credentials.update((items) =>
      items.map((item) => (item.id === updated.id ? updated : item)),
    );
  }
}
