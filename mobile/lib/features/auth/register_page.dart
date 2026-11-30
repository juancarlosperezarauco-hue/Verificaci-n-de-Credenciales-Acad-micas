import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/forms.dart';
import '../../core/countries.dart';
export '../../core/countries.dart';

const institutionTypes = {
  'ESCUELA': 'Escuela',
  'COLEGIO': 'Colegio',
  'UNIVERSIDAD': 'Universidad',
  'INSTITUTO': 'Instituto',
  'INSTITUTO_TECNICO': 'Instituto técnico',
  'ACADEMIA': 'Academia',
  'CENTRO_FORMACION': 'Centro de formación',
  'OTRO': 'Otra organización educativa',
};
const documentTypes = {
  'CI': 'Cédula de identidad',
  'DNI': 'Documento nacional de identidad',
  'PASAPORTE': 'Pasaporte',
  'OTRO': 'Otro',
};
List<FieldSpec> organizationFields() => [
  const FieldSpec('legalName', 'Nombre legal o razón social', maxLength: 160),
  const FieldSpec(
    'institutionType',
    'Tipo de organización educativa',
    options: institutionTypes,
  ),
  const FieldSpec('country', 'País', options: countries),
  const FieldSpec('region', 'Departamento o región', maxLength: 120),
  const FieldSpec('address', 'Dirección completa', maxLength: 500),
  const FieldSpec('phone', 'Teléfono de contacto', maxLength: 40),
  FieldSpec('contactEmail', 'Correo de contacto', validator: validEmail),
  const FieldSpec(
    'website',
    'Sitio web (opcional)',
    required: false,
    maxLength: 255,
  ),
  const FieldSpec(
    'domain',
    'Dominio institucional (opcional)',
    required: false,
  ),
  const FieldSpec(
    'taxId',
    'NIT, RUC o CUIT (opcional)',
    required: false,
    maxLength: 80,
  ),
  const FieldSpec(
    'educationLicense',
    'Licencia educativa (opcional)',
    required: false,
    maxLength: 120,
  ),
  const FieldSpec(
    'ministryRegistration',
    'Registro ministerial (opcional)',
    required: false,
  ),
  const FieldSpec(
    'accreditation',
    'Acreditación (opcional)',
    required: false,
    maxLength: 500,
  ),
  const FieldSpec('representativeName', 'Nombre completo del representante'),
  const FieldSpec(
    'documentType',
    'Tipo de documento del representante',
    options: {...documentTypes, 'CE': 'Carné de extranjería'},
  ),
  const FieldSpec(
    'documentNumber',
    'Número de documento del representante',
    maxLength: 80,
  ),
  const FieldSpec(
    'position',
    'Cargo del representante',
    maxLength: 100,
    options: {
      'Director/a': 'Director/a',
      'Rector/a': 'Rector/a',
      'Administrador/a': 'Administrador/a',
      'Representante legal': 'Representante legal',
      'Coordinador/a': 'Coordinador/a',
      'Encargado/a': 'Encargado/a',
      'Otro cargo': 'Otro cargo',
    },
  ),
  FieldSpec(
    'representativeEmail',
    'Correo institucional del administrador',
    validator: validEmail,
  ),
  const FieldSpec(
    'representativePhone',
    'Teléfono del representante',
    maxLength: 40,
  ),
];

Map<String, dynamic> organizationBody(Map<String, String> v) => {
  for (final key in [
    'legalName',
    'institutionType',
    'country',
    'region',
    'address',
    'phone',
    'contactEmail',
    'website',
    'domain',
    'taxId',
    'educationLicense',
    'ministryRegistration',
    'accreditation',
  ])
    key: v[key],
  'educationLevels': <String>[],
  'representative': {
    'fullName': v['representativeName'],
    'documentType': v['documentType'],
    'documentNumber': v['documentNumber'],
    'position': v['position'],
    'email': v['representativeEmail'],
    'phone': v['representativePhone'],
  },
};

Map<String, dynamic> organizationValues(Map<String, dynamic> data) => {
  ...data,
  'representativeName': data['representative']?['fullName'],
  'documentType': data['representative']?['documentType'],
  'documentNumber': data['representative']?['documentNumber'],
  'position': data['representative']?['position'],
  'representativeEmail': data['representative']?['email'],
  'representativePhone': data['representative']?['phone'],
};

class RegisterPage extends StatelessWidget {
  final AcademicApi api;
  final bool institution;
  const RegisterPage({super.key, required this.api, this.institution = false});
  @override
  Widget build(BuildContext context) => DataForm(
    title: institution ? 'Registrar institución' : 'Crear cuenta de estudiante',
    closeOnSave: false,
    submitLabel: 'Crear cuenta',
    fields: [
      if (institution)
        ...organizationFields()
      else
        FieldSpec('email', 'Correo electrónico', validator: validEmail),
      if (institution)
        FieldSpec(
          'organizationSlug',
          'Identificador de acceso de la organización',
          maxLength: 80,
          validator: (v) =>
              v != null && RegExp(r'^[a-z0-9][a-z0-9-]{2,79}$').hasMatch(v)
              ? null
              : 'Usa de 3 a 80 letras minúsculas, números o guiones.',
        ),
      FieldSpec(
        'password',
        'Contraseña',
        secret: true,
        maxLength: 72,
        validator: validPassword,
      ),
      FieldSpec(
        'confirmPassword',
        'Repite la contraseña',
        secret: true,
        maxLength: 72,
        validator: validPassword,
      ),
    ],
    onSave: (v) async {
      if (v['password'] != v['confirmPassword']) {
        throw const InputError('Las contraseñas no coinciden.');
      }
      if (institution) {
        await api.registerOrganization({
          'organizationSlug': v['organizationSlug'],
          'password': v['password'],
          'profile': organizationBody(v),
        });
      } else {
        await api.registerStudent(v['email']!, v['password']!);
      }
    },
  );
}
