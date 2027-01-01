output "vm_name" {
  value = data.azurerm_resources.smartambulance.resources[0].name
}

output "vm_id" {
  value = data.azurerm_resources.smartambulance.resources[0].id
}

output "vm_location" {
  value = data.azurerm_resources.smartambulance.resources[0].location
}

output "resource_group_name" {
  value = data.azurerm_resource_group.smartambulance.name
}

output "cpu_alert_name" {
  value = azurerm_monitor_metric_alert.cpu_alert.name
}

output "memory_alert_name" {
  value = azurerm_monitor_metric_alert.memory_alert.name
}

output "availability_alert_name" {
  value = azurerm_monitor_metric_alert.availability_alert.name
}