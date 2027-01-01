# Récupérer le groupe de ressources existant
data "azurerm_resource_group" "smartambulance" {
  name = var.resource_group_name
}

# Rechercher la VM existante
data "azurerm_resources" "smartambulance" {
  name                = var.vm_name
  resource_group_name = var.resource_group_name
  type                = "Microsoft.Compute/virtualMachines"
}

# Alerte CPU : dépassement de 80 %
resource "azurerm_monitor_metric_alert" "cpu_alert" {
  name                = "smartambulance-cpu-alert"
  resource_group_name = var.resource_group_name

  scopes = [
    data.azurerm_resources.smartambulance.resources[0].id
  ]

  description = "Alerte lorsque le CPU dépasse le seuil défini."
  severity    = 2
  enabled     = var.monitoring_enabled

  frequency   = "PT${var.evaluation_frequency}M"
  window_size = "PT15M"

  criteria {
    metric_namespace = "Microsoft.Compute/virtualMachines"
    metric_name      = "Percentage CPU"
    aggregation      = "Average"
    operator         = "GreaterThan"
    threshold        = var.cpu_threshold
  }
}

# Alerte mémoire : utilisation supérieure à 80 %
resource "azurerm_monitor_metric_alert" "memory_alert" {
  name                = "smartambulance-memory-alert"
  resource_group_name = var.resource_group_name

  scopes = [
    data.azurerm_resources.smartambulance.resources[0].id
  ]

  description = "Alerte lorsque la mémoire disponible devient insuffisante."
  severity    = 2
  enabled     = var.monitoring_enabled

  frequency   = "PT${var.evaluation_frequency}M"
  window_size = "PT15M"

  criteria {
    metric_namespace = "Microsoft.Compute/virtualMachines"
    metric_name      = "Available Memory Percentage"
    aggregation      = "Average"
    operator         = "LessThan"
    threshold        = 100 - var.memory_threshold
  }
}

# Alerte lorsque la VM devient indisponible
resource "azurerm_monitor_metric_alert" "availability_alert" {
  name                = "smartambulance-availability-alert"
  resource_group_name = var.resource_group_name

  scopes = [
    data.azurerm_resources.smartambulance.resources[0].id
  ]

  description = "Alerte lorsque la VM devient indisponible."
  severity    = 1
  enabled     = var.monitoring_enabled && var.availability_alert_enabled

  frequency   = "PT${var.evaluation_frequency}M"
  window_size = "PT15M"

  criteria {
    metric_namespace = "Microsoft.Compute/virtualMachines"
    metric_name      = "VmAvailabilityMetric"
    aggregation      = "Average"
    operator         = "LessThan"
    threshold        = 1
  }
}