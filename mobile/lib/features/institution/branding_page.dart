import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/documents.dart';
import '../../shared/forms.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class BrandingPage extends StatelessWidget {
  final AcademicApi api;
  const BrandingPage({super.key, required this.api});
  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Imagen y firma institucional',
    api: api,
    child: ResourcePanel(
      load: () async => {
        'branding': await api.get('/api/institution/profile'),
        if (!api.session.onboarding &&
            (api.session.can('CREDENTIAL_VIEW') ||
                api.session.can('SIGNING_MANAGE') ||
                api.session.can('CREDENTIAL_SIGN')))
          'signing': await api.get('/api/institution/signing-key'),
      },
      content: (context, data, run) {
        final b = data['branding'] as Json, signing = data['signing'] as Json?;
        return [
          InfoCard(
            title: b['name'] as String,
            subtitle: 'Identidad visual de tu organización',
            children: [
              if (b['logoUrl'] is String &&
                  (b['logoUrl'] as String).startsWith(
                    '/api/public/institutions/',
                  ))
                SizedBox(
                  height: 100,
                  child: Image.network(
                    '${api.server}${b['logoUrl']}',
                    errorBuilder: (_, _, _) =>
                        const Icon(Icons.school_outlined, size: 60),
                  ),
                ),
              Text('Estilo: ${b['brandingStyle']}'),
              Text(
                'Firmante: ${b['signatoryName'] ?? 'Sin completar'} · ${b['signatoryTitle'] ?? ''}',
              ),
              Text(
                'Documento institucional: ${b['verificationDocumentName'] ?? 'Sin adjuntar'}',
              ),
            ],
          ),
          if (api.session.can('ORGANIZATION_UPDATE')) ...[
            FilledButton.icon(
              icon: const Icon(Icons.palette_outlined),
              label: const Text('Personalizar colores y firmante'),
              onPressed: () => run(() async {
                await Navigator.of(context).push<bool>(
                  MaterialPageRoute(
                    builder: (_) => DataForm(
                      title: 'Personalizar institución',
                      initial: b,
                      fields: [
                        for (final entry in const {
                          'primaryColor': 'Color principal',
                          'secondaryColor': 'Color secundario',
                          'accentColor': 'Color de acento',
                        }.entries)
                          FieldSpec(
                            entry.key,
                            '${entry.value} (#RRGGBB)',
                            maxLength: 7,
                            validator: (v) =>
                                v != null &&
                                    RegExp(r'^#[0-9a-fA-F]{6}$').hasMatch(v)
                                ? null
                                : 'Escribe un color válido, por ejemplo #2563EB.',
                          ),
                        const FieldSpec(
                          'brandingStyle',
                          'Estilo',
                          options: {
                            'MODERNO': 'Moderno',
                            'CLASICO': 'Clásico',
                            'MINIMALISTA': 'Minimalista',
                          },
                        ),
                        const FieldSpec(
                          'signatoryName',
                          'Nombre del firmante',
                          required: false,
                        ),
                        const FieldSpec(
                          'signatoryTitle',
                          'Cargo del firmante',
                          required: false,
                        ),
                      ],
                      onSave: (v) => api.patch('/api/institution/profile', v),
                    ),
                  ),
                );
              }),
            ),
            OutlinedButton.icon(
              icon: const Icon(Icons.image_outlined),
              label: const Text('Subir logo (JPEG o PNG, hasta 2 MiB)'),
              onPressed: () => run(
                () => NativeDocuments.upload(
                  api,
                  '/api/institution/profile/logo',
                  images: true,
                ),
              ),
            ),
            OutlinedButton.icon(
              icon: const Icon(Icons.upload_file),
              label: const Text('Adjuntar documento institucional'),
              onPressed: () => run(
                () => NativeDocuments.upload(
                  api,
                  '/api/institution/profile/verification-document',
                ),
              ),
            ),
          ],
          if (b['verificationDocumentName'] != null)
            TextButton(
              onPressed: () => run(
                () => NativeDocuments.preview(
                  context,
                  api,
                  '/api/institution/profile/verification-document',
                  b['verificationDocumentName'] as String,
                ),
              ),
              child: const Text('Consultar documento institucional'),
            ),
          if (signing != null) ...[
            const SizedBox(height: 20),
            InfoCard(
              title: 'Firma digital',
              subtitle: signing['configured'] == true
                  ? (signing['testOnly'] == true
                        ? 'Certificado de prueba configurado'
                        : 'Certificado institucional configurado')
                  : 'Sin certificado configurado',
              children: [
                if (signing['fingerprint'] != null)
                  SelectableText('Huella: ${signing['fingerprint']}'),
                if (signing['expiresAt'] != null)
                  Text('Vencimiento: ${signing['expiresAt']}'),
                if (api.session.can('SIGNING_MANAGE') &&
                    signing['demoAvailable'] == true &&
                    signing['configured'] != true)
                  OutlinedButton(
                    onPressed: () => run(() async {
                      if (!await confirmAction(
                        context,
                        'Configurar firma de demostración',
                        'Se creará un certificado de prueba para esta institución. Los documentos lo indicarán y no acreditará validez legal.',
                      )) {
                        return;
                      }
                      await api.post('/api/institution/signing-key/demo', {
                        'required': true,
                      });
                    }),
                    child: const Text('Crear certificado de prueba'),
                  ),
              ],
            ),
            const Text(
              'El certificado institucional real y su clave privada se administran desde la consola web segura.',
            ),
          ],
        ];
      },
    ),
  );
}
