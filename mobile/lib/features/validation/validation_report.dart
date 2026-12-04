const handsetCases = <({String id, String title, String expected})>[
  (
    id: 'install',
    title: 'Instalación y acceso',
    expected: 'La versión nueva abre y permite iniciar sesión con la cuenta correcta.',
  ),
  (
    id: 'camera',
    title: 'Cámara y QR individual',
    expected: 'Lee un certificado emitido y comprueba su titular/institución. Un código inexistente debe rechazarse.',
  ),
  (
    id: 'selection',
    title: 'QR de selección compartida',
    expected: 'Elige dos documentos y abre el QR en otro dispositivo. Solo aparecen esos documentos. Desactívalo y comprueba el rechazo del mismo enlace.',
  ),
  (
    id: 'pdf',
    title: 'Guardar y abrir PDF',
    expected: 'Descarga el PDF, elige su ubicación y ábrelo completo en el visor del teléfono.',
  ),
  (
    id: 'permissions',
    title: 'Cámara denegada',
    expected: 'Si deniegas el permiso de cámara, la app informa el problema y puedes introducir el código manualmente.',
  ),
  (
    id: 'network',
    title: 'Pérdida y recuperación de conexión',
    expected: 'Sin conexión aparece un mensaje; después de restaurarla puedes reintentar y consultar sin resultados incorrectos.',
  ),
];
const handsetResults = {
  'PENDING': 'Pendiente',
  'PASS': 'Comprobé el resultado esperado',
  'FAIL': 'Encontré un fallo',
  'BLOCKED': 'No pude realizar la prueba',
};

Map<String, String> safeDeviceDetails(Map<Object?, Object?> values) {
  final result = <String, String>{};
  for (final key in [
    'manufacturer',
    'model',
    'androidVersion',
    'apiLevel',
    'appVersion',
    'versionCode',
  ]) {
    final value = values[key];
    if (value is! String && value is! num) continue;
    final text = value.toString().replaceAll(RegExp(r'[\x00-\x1f\x7f]'), '');
    result[key] = text.length > 80 ? text.substring(0, 80) : text;
  }
  return result;
}

Map<String, dynamic> handsetReport(
  Map<String, String> device,
  Map<String, String> results,
  String startedAt, {
  int? probeStatus,
}) => {
  'kind': 'android-handset-validation',
  'schemaVersion': 1,
  'source': 'USER_REPORTED',
  'startedAt': startedAt,
  'exportedAt': DateTime.now().toUtc().toIso8601String(),
  'device': safeDeviceDetails(device),
  'institutionalAcceptance': 'NOT_RECORDED',
  'serviceProbe': {'kind': 'AUTOMATED_NETWORK_ONLY', 'httpStatus': probeStatus},
  'items': [
    for (final c in handsetCases)
      {
        'id': c.id,
        'result': handsetResults.containsKey(results[c.id])
            ? results[c.id]
            : 'PENDING',
        'source': 'USER_REPORTED',
      },
  ],
};
