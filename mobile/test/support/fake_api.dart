import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:credential_wallet/core/api.dart';
import 'package:credential_wallet/core/session.dart';

class FakeStorage implements TokenStorage {
  String? value;
  bool fail = false;
  @override
  Future<String?> read() async => value;
  @override
  Future<void> write(String value) async {
    if (fail) throw StateError('Storage unavailable');
    this.value = value;
  }

  @override
  Future<void> delete() async {
    value = null;
  }
}

ResponseBody jsonResponse(Object? value, {int status = 200}) =>
    ResponseBody.fromString(
      jsonEncode(value),
      status,
      headers: {
        Headers.contentTypeHeader: ['application/json'],
      },
    );

class RoutingAdapter implements HttpClientAdapter {
  final requests = <RequestOptions>[];
  FutureOr<ResponseBody> Function(RequestOptions) handle;
  RoutingAdapter(this.handle);
  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? stream,
    Future<void>? cancel,
  ) async {
    requests.add(options);
    return handle(options);
  }

  @override
  void close({bool force = false}) {}
}

AcademicApi fakeApi(RoutingAdapter adapter, {AcademicSession? session}) =>
    AcademicApi(
      'https://academic.example.test',
      session ?? AcademicSession(FakeStorage()),
      client: Dio()..httpClientAdapter = adapter,
    );

Map<String, dynamic> access(
  String role, {
  String? tenant,
  List<String> permissions = const [],
  bool onboarding = false,
}) => {
  'role': role,
  'tenantId': tenant,
  'userId': 'user-1',
  'permissions': permissions,
  'onboarding': onboarding,
};
