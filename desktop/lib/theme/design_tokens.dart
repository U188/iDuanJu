import 'dart:core';

abstract final class IdjSpacing {
  static const double xs = 4;
  static const double sm = 8;
  static const double md = 12;
  static const double lg = 16;
  static const double xl = 24;
  static const double xxl = 32;
  static const double xxxl = 48;
  static const double xxxxl = 64;

  const IdjSpacing._();
}

abstract final class IdjRadii {
  static const double small = 8;
  static const double medium = 14;
  static const double large = 22;
  static const double floating = 999;

  const IdjRadii._();
}

abstract final class IdjMotionTokens {
  static const Duration press = Duration(milliseconds: 160);
  static const Duration selection = Duration(milliseconds: 320);
  static const Duration panel = Duration(milliseconds: 420);
  static const Duration continuity = Duration(milliseconds: 520);
  static const Duration state = Duration(milliseconds: 220);
  static const Duration reduced = Duration(milliseconds: 150);

  const IdjMotionTokens._();
}
