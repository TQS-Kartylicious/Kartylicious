package pt.ua.kartylicious.municipal;

final class MunicipalMessages {
  static final String POSITIVE_VALUE = "The value must be a positive number.";
  static final String CAPACITY_BELOW_OCCUPANCY =
      "Capacity cannot be lower than the number of karts currently parked.";
  static final String INVALID_HUB = "Invalid hub.";
  static final String END_BEFORE_START = "The end date must be after the start date.";
  static final String DATES_REQUIRED = "The start date and end date are required.";
  static final String INVALID_DATE = "The start and end dates must use the YYYY-MM-DD format.";
  static final String NO_PERIOD_DATA = "No data available for this period.";

  private MunicipalMessages() {
  }
}
